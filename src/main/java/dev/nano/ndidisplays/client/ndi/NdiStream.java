package dev.nano.ndidisplays.client.ndi;

import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.logging.LogUtils;
import dev.nano.ndidisplays.NdiDisplays;
import dev.nano.ndidisplays.client.render.ExternalGlTexture;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.ResourceLocation;
import dev.nano.ndidisplays.relay.RelayAudio;
import me.walkerknapp.devolay.DevolayAudioFrame;
import me.walkerknapp.devolay.DevolayFrameType;
import me.walkerknapp.devolay.DevolayReceiver;
import me.walkerknapp.devolay.DevolayVideoFrame;
import org.lwjgl.opengl.GL11C;
import org.lwjgl.opengl.GL12C;
import org.lwjgl.opengl.GL15C;
import org.lwjgl.opengl.GL21C;
import org.lwjgl.opengl.GL30C;
import org.lwjgl.system.MemoryUtil;
import org.slf4j.Logger;

import java.nio.ByteBuffer;

/**
 * One NDI receiver. A daemon thread captures BGRA frames into a CPU-side back
 * buffer; the render thread uploads the latest frame into a GL texture (with
 * mipmaps, so the shader can pick the correct scaling LOD per LED) on demand.
 */
public class NdiStream {

    private static final Logger LOGGER = LogUtils.getLogger();

    /** Give up on a connected source that has sent no video for this long and re-resolve it. */
    private static final long SOURCE_TIMEOUT_MS = 10_000;
    /** Backoff after a receiver fault, so a broken source cannot spin the thread. */
    private static final long RECONNECT_DELAY_MS = 2_000;
    /** Sanity bound per axis — well past 8K, but far short of a corrupt value. */
    private static final int MAX_DIMENSION = 16_384;
    /** Sanity bound on one frame's byte count (1 GiB). */
    private static final long MAX_FRAME_BYTES = 1L << 30;

    private final String requestedName;
    private final Thread thread;
    private volatile boolean running = true;
    private volatile long lastUsed = System.currentTimeMillis();
    private boolean unknownFrameTypeLogged;
    private boolean badGeometryLogged;

    /** Deliberate-leak visibility: how many receivers this session has abandoned (see run()). */
    private static final java.util.concurrent.atomic.AtomicInteger ABANDONED_RECEIVERS =
            new java.util.concurrent.atomic.AtomicInteger();

    /** Every stream whose thread may still be inside the NDI runtime. */
    private static final java.util.Set<NdiStream> ALIVE = java.util.concurrent.ConcurrentHashMap.newKeySet();
    /** Receivers nothing uses any more: kept, not destroyed, until the game exits. */
    private static final java.util.Queue<DevolayReceiver> ABANDONED = new java.util.concurrent.ConcurrentLinkedQueue<>();

    /** One picture in memory. {@code users} counts whoever is reading or filling it right now. */
    private static final class Frame {
        ByteBuffer data;
        int width;
        int height;
        int stride;
        long seq;
        int users;
    }

    private final NdiAudio audio;
    /** Gets the sound as it comes in, on the receiving thread, to pass it on. */
    private volatile java.util.function.Consumer<RelayAudio.Mono> tap;
    /** Sound is only taken from the network while someone listens. */
    private volatile long listenedAt;
    private static final long LISTEN_MS = 2_000L;

    /** The sound of this source; ask again every tick for as long as it is wanted. */
    public NdiAudio listen() {
        listenedAt = System.currentTimeMillis();
        return audio;
    }

    public boolean isListenedTo() {
        return System.currentTimeMillis() - listenedAt < LISTEN_MS;
    }

    /** Whether sound has come in lately. */
    public boolean heardWithin(long ms) {
        return audio.heard(ms);
    }

    /** Relay input: sound unpacked from the server's stream. */
    public void pushAudio(float[] mono, int rate) {
        audio.write(mono, rate);
    }

    /** Like {@link #listen}, for whoever passes the sound on. */
    public void tap(java.util.function.Consumer<RelayAudio.Mono> to) {
        listen();
        tap = to;
    }

    public void untap(java.util.function.Consumer<RelayAudio.Mono> from) {
        if (tap == from) {
            tap = null;
        }
    }

    /** Guards the fields below and every {@link Frame#users}; never held while pixels are copied. */
    private final Object frameLock = new Object();
    private final java.util.List<Frame> frames = new java.util.ArrayList<>(3);
    /** The newest complete picture, or null before the first. */
    private Frame latest;
    private long frameSeq;
    private boolean closed;

    /** Copies pictures into the graphics driver's memory, off the render thread. */
    private static final java.util.concurrent.ExecutorService COPIERS =
            java.util.concurrent.Executors.newFixedThreadPool(2, r -> {
                Thread t = new Thread(r, "NDI-Upload");
                t.setDaemon(true);
                return t;
            });

    // Render thread only. A picture goes to the GPU in two steps: a copier fills the mapped pixel
    // buffer, then a later frame hands the finished buffer to the texture.
    private int pbo;
    private java.util.concurrent.Future<?> copying;
    private int copyWidth;
    private int copyHeight;
    private int copyStride;
    private long copySeq;

    private int glId;
    private int allocatedWidth = -1;
    private int allocatedHeight = -1;
    private ResourceLocation textureLocation;
    private static int nextTextureIndex = 0;

    /** Server relay source name this stream is fed from, or null for a local NDI receiver. */
    private final String relayName;
    private final long createdAt = System.currentTimeMillis();
    private long uploadedFrameSeq;
    private volatile double sourceFps;

    /** Render-thread revision: changes only when the texture pixels change. */
    public long getUploadedFrameSequence() {
        return uploadedFrameSeq;
    }

    /** A frame to fill, held for the caller, or null once the stream is closed. */
    private Frame startFrame(int size) {
        synchronized (frameLock) {
            if (closed) {
                return null;
            }
            Frame free = null;
            for (Frame frame : frames) {
                if (frame != latest && frame.users == 0) {
                    free = frame;
                    break;
                }
            }
            if (free == null) {
                free = new Frame();
                frames.add(free);
            }
            if (free.data == null || free.data.capacity() < size
                    || free.data.capacity() / 4 > size) { // the source has gone from 4K to something small {
                MemoryUtil.memFree(free.data);
                free.data = null;
                free.data = MemoryUtil.memAlloc(size);
            }
            free.users = 1;
            return free;
        }
    }

    private void finishFrame(Frame frame, int width, int height, int stride) {
        synchronized (frameLock) {
            frame.width = width;
            frame.height = height;
            frame.stride = stride;
            frame.seq = ++frameSeq;
            latest = frame;
            release(frame);
        }
    }

    /** The newest picture if it is not {@code seen} already, held until {@link #release}. */
    private Frame hold(long seen) {
        synchronized (frameLock) {
            if (closed || latest == null || latest.seq == seen) {
                return null;
            }
            latest.users++;
            return latest;
        }
    }

    private void release(Frame frame) {
        synchronized (frameLock) {
            if (--frame.users == 0 && closed) {
                MemoryUtil.memFree(frame.data);
                frame.data = null;
            }
        }
    }

    NdiStream(String requestedName) {
        this.requestedName = requestedName;
        this.relayName = null;
        this.audio = new NdiAudio(false);
        this.thread = new Thread(this::run, "NDI-Receive-" + requestedName);
        this.thread.setDaemon(true);
        ALIVE.add(this);
        this.thread.start();
    }

    /**
     * A stream with no NDI receiver behind it: frames arrive from the Minecraft server's
     * relay through {@link #pushFrame}. This is what lets a player with no NDI runtime, or
     * no route to the source's LAN, still see the picture.
     */
    private NdiStream(String requestedName, String relayName) {
        this.requestedName = requestedName;
        this.relayName = relayName;
        this.audio = new NdiAudio(true);
        this.thread = null;
    }

    static NdiStream relayed(String requestedName, String relayName) {
        return new NdiStream(requestedName, relayName);
    }

    public boolean isRelayed() {
        return relayName != null;
    }

    /** The relay source name, or null for a local receiver. */
    public String getRelayName() {
        return relayName;
    }

    public long getCreatedAt() {
        return createdAt;
    }

    /** Pictures received so far, from NDI or the relay. */
    public long framesReceived() {
        synchronized (frameLock) {
            return frameSeq;
        }
    }

    /** The frame rate the NDI source says it has, or 0 before its first picture. */
    public double sourceFps() {
        return sourceFps;
    }

    /** Whether a frame has ever reached the back buffer (local or relayed). */
    public boolean hasFrame() {
        synchronized (frameLock) {
            return latest != null;
        }
    }

    /**
     * Relay input: a tightly packed BGRA frame decoded from the server's stream. Copied
     * into the same back buffer a local receiver fills, so renderers cannot tell the two
     * apart.
     */
    public void pushFrame(ByteBuffer bgra, int width, int height) {
        if (width <= 0 || height <= 0 || width > MAX_DIMENSION || height > MAX_DIMENSION) {
            return;
        }
        int size = width * height * 4;
        if (bgra.remaining() < size) {
            return;
        }
        fill(bgra, size, width, height, width * 4);
    }

    private void fill(ByteBuffer src, int size, int width, int height, int stride) {
        Frame frame = startFrame(size);
        if (frame == null) {
            return;
        }
        ByteBuffer from = src.duplicate(); // the relay's is an ordinary Java array, NDI's is native memory
        from.limit(from.position() + size);
        frame.data.clear();
        frame.data.put(from).flip();
        finishFrame(frame, width, height, stride);
    }

    /** Looks at a frame while it is held; {@code bgra} must not be kept. */
    public interface FrameReader {
        void read(ByteBuffer bgra, int width, int height, int stride) throws Exception;
    }

    /**
     * Shows {@code reader} the newest frame, unless that is still number {@code afterSeq}. Frames keep
     * arriving meanwhile: nothing waits for the reader.
     *
     * @return the number of the newest frame the reader has seen
     */
    public long readNewest(long afterSeq, FrameReader reader) throws Exception {
        Frame frame = hold(afterSeq);
        if (frame == null) {
            return afterSeq;
        }
        try {
            reader.read(frame.data, frame.width, frame.height, frame.stride);
            return frame.seq;
        } finally {
            release(frame);
        }
    }

    void touch() {
        lastUsed = System.currentTimeMillis();
    }

    long getLastUsed() {
        return lastUsed;
    }

    public boolean hasVideo() {
        synchronized (frameLock) {
            return latest != null || allocatedWidth > 0;
        }
    }

    /**
     * Owns exactly one receiver and one frame for the stream's whole life. When the source
     * disappears or the connection faults, the receiver is *retargeted* with connect(),
     * never destroyed: NDIlib_recv_destroy is implicated in every JVM crash seen with the
     * NDI 6 runtime, so it runs once per stream, on shutdown. A fault must never end this
     * thread either — the renderer keeps the stream alive by touching it every frame, so a
     * dead thread would leave the wall permanently black until a game restart.
     */
    private void run() {
        DevolayReceiver receiver = null;
        DevolayVideoFrame videoFrame = null;
        DevolayAudioFrame audioFrame = null;
        try {
            receiver = new DevolayReceiver(DevolayReceiver.ColorFormat.BGRX_BGRA,
                    DevolayReceiver.RECEIVE_BANDWIDTH_HIGHEST, true, null);
            videoFrame = new DevolayVideoFrame();
            audioFrame = new DevolayAudioFrame();
            while (running) {
                try {
                    if (!NdiManager.connectReceiver(receiver, requestedName)) {
                        Thread.sleep(1000);
                        continue;
                    }
                    receive(receiver, videoFrame, audioFrame);
                } catch (InterruptedException e) {
                    return;
                } catch (Throwable t) {
                    LOGGER.warn("[ndidisplays] NDI stream '{}' faulted, reconnecting: {}",
                            requestedName, t.toString());
                    sleepOrStop(RECONNECT_DELAY_MS);
                }
            }
        } catch (Throwable t) {
            LOGGER.warn("[ndidisplays] NDI stream '{}' could not start: {}", requestedName, t.toString());
        } finally {
            // The frame must be released first — a captured frame's buffer is owned by the
            // receiver and DevolayVideoFrame.close() frees it *through* that receiver.
            closeQuietly(videoFrame);
            closeQuietly(audioFrame);
            if (receiver != null) {
                // Kept, but not connected: it would go on pulling the whole video for as long as
                // the game runs, and every one left behind takes that much of the line again.
                try {
                    receiver.connect(null);
                } catch (Throwable t) {
                    LOGGER.warn("[ndidisplays] disconnecting from NDI source '{}' failed: {}", requestedName, t.toString());
                }
                ABANDONED.add(receiver);
            }
            ALIVE.remove(this);
            int abandoned = ABANDONED_RECEIVERS.incrementAndGet();
            if (abandoned % 8 == 0) {
                LOGGER.info("[ndidisplays] {} NDI receivers abandoned this session (deliberate:"
                        + " destroying one mid-game has crashed the NDI 6 runtime); each keeps a few MB and"
                        + " worker threads until the game closes", abandoned);
            }
            // The receiver is deliberately ABANDONED, never destroyed. Every JVM crash
            // observed with the NDI 6 runtime has been inside NDIlib_recv_destroy — either
            // an immediate access violation or silent heap corruption detonating at a later
            // free — including on the very first, perfectly ordered destroy of an idle
            // receiver. Until Devolay ships natives built against NDI 5/6, leaking a
            // receiver (streams are evicted only after 15s unused, so a handful per
            // session) is strictly better than a process crash. They are destroyed in
            // closeForExit(), because leaving them to the process teardown crashes too.
        }
    }

    /** Pumps frames from one connected receiver until the source goes quiet or we stop. */
    private void receive(DevolayReceiver receiver, DevolayVideoFrame videoFrame, DevolayAudioFrame audioFrame) {
        long lastVideo = System.currentTimeMillis();
        while (running) {
            DevolayFrameType type;
            try {
                type = receiver.receiveCapture(videoFrame,
                        isListenedTo() ? audioFrame : null, null, 500);
            } catch (IllegalArgumentException unknownType) {
                // Devolay 2.1.0 predates the newer NDI runtimes: NDI 6 emits control
                // frame type 101, which its enum cannot map, so receiveCapture throws.
                // These are never video frames, so treat them as an idle poll. Letting
                // the exception escape used to kill this thread and then crash the JVM
                // while tearing down a receiver with the capture still outstanding.
                if (!unknownFrameTypeLogged) {
                    unknownFrameTypeLogged = true;
                    LOGGER.info("[ndidisplays] NDI source '{}' sends a frame type this NDI binding"
                            + " does not know ({}); ignoring those frames",
                            requestedName, unknownType.getMessage());
                }
                type = null;
            }
            if (type == DevolayFrameType.VIDEO) {
                copyFrame(videoFrame);
                lastVideo = System.currentTimeMillis();
            } else if (type == DevolayFrameType.AUDIO) {
                RelayAudio.Mono sound = RelayAudio.mono(audioFrame);
                if (sound != null) {
                    audio.write(sound.samples(), sound.rate());
                    var to = tap;
                    if (to != null) {
                        to.accept(sound);
                    }
                }
                lastVideo = System.currentTimeMillis(); // a source of sound alone is alive too
            } else if (System.currentTimeMillis() - lastVideo > SOURCE_TIMEOUT_MS) {
                return; // source likely gone; re-resolve by name
            }
        }
    }

    private void sleepOrStop(long millis) {
        try {
            Thread.sleep(millis);
        } catch (InterruptedException e) {
            running = false;
        }
    }

    /** Once per stream: a broken source would otherwise log at the frame rate. */
    private void logBadGeometryOnce(int width, int height, int stride) {
        if (badGeometryLogged) {
            return;
        }
        badGeometryLogged = true;
        LOGGER.warn("[ndidisplays] NDI source '{}' delivered a frame with inconsistent geometry"
                + " ({}x{}, stride {}); dropping frames like it", requestedName, width, height, stride);
    }

    private static void closeQuietly(AutoCloseable resource) {
        if (resource == null) {
            return;
        }
        try {
            resource.close();
        } catch (Throwable t) {
            LOGGER.warn("[ndidisplays] releasing an NDI resource failed: {}", t.toString());
        }
    }

    /**
     * Copies a captured frame into the CPU-side back buffer.
     *
     * The geometry is validated rather than trusted. {@link #uploadIfNeeded()} hands the
     * buffer to {@code glTexSubImage2D} with {@code GL_UNPACK_ROW_LENGTH = stride / 4},
     * and OpenGL cannot bounds-check a raw pointer — so a frame whose reported dimensions
     * do not match the bytes actually delivered would make the driver read past the
     * allocation and take the process down. Anything inconsistent is dropped instead.
     */
    private void copyFrame(DevolayVideoFrame frame) {
        ByteBuffer src = frame.getData();
        if (src == null) {
            return;
        }
        int rate = frame.getFrameRateN();
        int per = frame.getFrameRateD();
        sourceFps = rate > 0 && per > 0 ? (double) rate / per : 0;
        int width = frame.getXResolution();
        int height = frame.getYResolution();
        int stride = frame.getLineStride();
        // Long math: a corrupt stride/height would overflow int and yield a negative size.
        long required = (long) stride * height;
        if (width <= 0 || height <= 0 || width > MAX_DIMENSION || height > MAX_DIMENSION
                || stride < (long) width * 4 || required > MAX_FRAME_BYTES) {
            logBadGeometryOnce(width, height, stride);
            return;
        }
        src.rewind();
        if (src.remaining() < required) {
            // A short buffer means the upload would read beyond it; skip this frame.
            logBadGeometryOnce(width, height, stride);
            return;
        }
        fill(src, (int) required, width, height, stride);
    }

    /**
     * Render thread only: brings the newest captured frame into the GL texture, over two calls.
     * Nothing here copies pixels or waits for anyone who does, so a 4K source costs the game no
     * more than a small one; the picture is one game frame later for it.
     */
    public void uploadIfNeeded() {
        RenderSystem.assertOnRenderThread();
        if (copying != null) {
            if (!copying.isDone()) {
                return;
            }
            finishUpload();
        }
        Frame frame = hold(copySeq);
        if (frame == null) {
            return;
        }
        copySeq = frame.seq;
        copyWidth = frame.width;
        copyHeight = frame.height;
        copyStride = frame.stride;
        // Belt and braces: OpenGL cannot bounds-check what we hand it, so verify the exact byte
        // span really is inside the buffer. Dropping a frame is always better than a native crash.
        int size = frame.data.limit();
        long needed = (long) (copyHeight - 1) * (copyStride / 4) * 4L + (long) copyWidth * 4L;
        if (needed > size) {
            logBadGeometryOnce(copyWidth, copyHeight, copyStride);
            release(frame);
            return;
        }
        if (pbo == 0) {
            pbo = GL15C.glGenBuffers();
        }
        GL15C.glBindBuffer(GL21C.GL_PIXEL_UNPACK_BUFFER, pbo);
        // Fresh storage every time: the driver may still be reading the last picture out of the old.
        GL15C.glBufferData(GL21C.GL_PIXEL_UNPACK_BUFFER, size, GL15C.GL_STREAM_DRAW);
        ByteBuffer mapped = GL30C.glMapBufferRange(GL21C.GL_PIXEL_UNPACK_BUFFER, 0, size,
                GL30C.GL_MAP_WRITE_BIT | GL30C.GL_MAP_INVALIDATE_BUFFER_BIT);
        GL15C.glBindBuffer(GL21C.GL_PIXEL_UNPACK_BUFFER, 0);
        if (mapped == null) {
            try {
                toTexture(frame.data);
            } finally {
                release(frame);
            }
            return;
        }
        copying = COPIERS.submit(() -> {
            try {
                MemoryUtil.memCopy(MemoryUtil.memAddress(frame.data), MemoryUtil.memAddress(mapped), size);
            } finally {
                release(frame);
            }
        });
    }

    private void finishUpload() {
        copying = null;
        GL15C.glBindBuffer(GL21C.GL_PIXEL_UNPACK_BUFFER, pbo);
        try {
            if (GL15C.glUnmapBuffer(GL21C.GL_PIXEL_UNPACK_BUFFER)) {
                toTexture(null);
            }
        } finally {
            // Vanilla uploads from plain memory and would read this buffer instead.
            GL15C.glBindBuffer(GL21C.GL_PIXEL_UNPACK_BUFFER, 0);
        }
    }

    /** Uploads {@code pixels}, or the bound pixel buffer when null. */
    private void toTexture(ByteBuffer pixels) {
        if (glId == 0) {
            glId = GlStateManager._genTexture();
            textureLocation = new ResourceLocation(NdiDisplays.MODID, "ndi_stream_" + (nextTextureIndex++));
            Minecraft.getInstance().getTextureManager().register(textureLocation, new ExternalGlTexture(glId));
        }
        // Every pixel-store parameter the upload depends on is set explicitly. GL
        // pixel-store state is global and vanilla leaves it dirty: NativeImage.upload()
        // sets SKIP_PIXELS/SKIP_ROWS when it pushes an atlas sub-region and never
        // restores them, so inheriting a non-zero SKIP_ROWS here would make the driver
        // start reading whole rows past the end of the picture and kill the process.
        GlStateManager._bindTexture(glId);
        GL11C.glPixelStorei(GL11C.GL_UNPACK_ROW_LENGTH, copyStride / 4);
        GL11C.glPixelStorei(GL11C.GL_UNPACK_SKIP_ROWS, 0);
        GL11C.glPixelStorei(GL11C.GL_UNPACK_SKIP_PIXELS, 0);
        GL11C.glPixelStorei(GL11C.GL_UNPACK_ALIGNMENT, 4);
        long address = pixels == null ? 0L : MemoryUtil.memAddress(pixels);
        if (allocatedWidth != copyWidth || allocatedHeight != copyHeight) {
            GL11C.glTexImage2D(GL11C.GL_TEXTURE_2D, 0, GL11C.GL_RGBA8, copyWidth, copyHeight,
                    0, GL12C.GL_BGRA, GL11C.GL_UNSIGNED_BYTE, address);
            allocatedWidth = copyWidth;
            allocatedHeight = copyHeight;
            GL11C.glTexParameteri(GL11C.GL_TEXTURE_2D, GL11C.GL_TEXTURE_MIN_FILTER, GL11C.GL_LINEAR_MIPMAP_LINEAR);
            GL11C.glTexParameteri(GL11C.GL_TEXTURE_2D, GL11C.GL_TEXTURE_MAG_FILTER, GL11C.GL_LINEAR);
            GL11C.glTexParameteri(GL11C.GL_TEXTURE_2D, GL11C.GL_TEXTURE_WRAP_S, GL12C.GL_CLAMP_TO_EDGE);
            GL11C.glTexParameteri(GL11C.GL_TEXTURE_2D, GL11C.GL_TEXTURE_WRAP_T, GL12C.GL_CLAMP_TO_EDGE);
        } else {
            GL11C.glTexSubImage2D(GL11C.GL_TEXTURE_2D, 0, 0, 0, copyWidth, copyHeight,
                    GL12C.GL_BGRA, GL11C.GL_UNSIGNED_BYTE, address);
        }
        GL11C.glPixelStorei(GL11C.GL_UNPACK_ROW_LENGTH, 0);
        GL30C.glGenerateMipmap(GL11C.GL_TEXTURE_2D);
        uploadedFrameSeq = copySeq;
    }

    /** Taps per axis per rectangle in {@link #sampleRects}; 36 samples is plenty for a mean. */
    private static final int TAPS_PER_AXIS = 6;

    /**
     * Mean colour of a set of rectangles of the newest frame, as 0..1 components.
     *
     * For content-driven lighting: a screen needs to know roughly what colour it is throwing,
     * per region of its surface. This reads the CPU-side frame the receiver already holds rather
     * than reading back from the GL texture, because a {@code glGetTexImage} of even a 1x1 mip
     * forces a pipeline sync, and this runs for every visible screen every few frames. Sparse by
     * design — a fixed number of taps per rectangle whatever the frame size, so a 4K source costs
     * the same as a 720p one.
     *
     * Averaged in linear light (gamma 2.0 approximation) rather than on the stored values, since
     * averaging gamma-encoded numbers biases towards the darks and would leave every light dimmer
     * than its picture looks.
     *
     * @param rects {@code count} rectangles, each u0,v0,u1,v1 in 0..1 texture space
     * @param count how many rectangles to read from {@code rects}
     * @param out   receives {@code count * 3} components; untouched when this returns false
     * @return false until a frame has arrived
     */
    public boolean sampleRects(float[] rects, int count, float[] out) {
        Frame frame = hold(-1L);
        if (frame == null) {
            return false;
        }
        try {
            ByteBuffer frameData = frame.data;
            int frameWidth = frame.width;
            int frameHeight = frame.height;
            int limit = frameData.limit();
            for (int i = 0; i < count; i++) {
                float u0 = rects[i * 4];
                float v0 = rects[i * 4 + 1];
                float u1 = rects[i * 4 + 2];
                float v1 = rects[i * 4 + 3];
                double sumR = 0.0;
                double sumG = 0.0;
                double sumB = 0.0;
                int taps = 0;
                for (int sy = 0; sy < TAPS_PER_AXIS; sy++) {
                    float fv = v0 + (v1 - v0) * ((sy + 0.5F) / TAPS_PER_AXIS);
                    int py = Math.max(0, Math.min((int) (fv * frameHeight), frameHeight - 1));
                    for (int sx = 0; sx < TAPS_PER_AXIS; sx++) {
                        float fu = u0 + (u1 - u0) * ((sx + 0.5F) / TAPS_PER_AXIS);
                        int px = Math.max(0, Math.min((int) (fu * frameWidth), frameWidth - 1));
                        long off = (long) py * frame.stride + (long) px * 4L;
                        if (off < 0L || off + 2L >= limit) {
                            continue;
                        }
                        int base = (int) off;
                        int b = frameData.get(base) & 0xFF;
                        int g = frameData.get(base + 1) & 0xFF;
                        int r = frameData.get(base + 2) & 0xFF;
                        sumR += (double) r * r;
                        sumG += (double) g * g;
                        sumB += (double) b * b;
                        taps++;
                    }
                }
                int o = i * 3;
                if (taps == 0) {
                    out[o] = 0.0F;
                    out[o + 1] = 0.0F;
                    out[o + 2] = 0.0F;
                } else {
                    out[o] = (float) Math.sqrt(sumR / taps) / 255.0F;
                    out[o + 1] = (float) Math.sqrt(sumG / taps) / 255.0F;
                    out[o + 2] = (float) Math.sqrt(sumB / taps) / 255.0F;
                }
            }
            return true;
        } finally {
            release(frame);
        }
    }

    /** 0 until the first frame has been uploaded. */
    public int getTextureId() {
        return allocatedWidth > 0 ? glId : 0;
    }

    /** Null until the first frame has been uploaded. */
    public ResourceLocation getTextureLocation() {
        return allocatedWidth > 0 ? textureLocation : null;
    }

    /** Source frame width in pixels, or 0 until the first frame has been uploaded. */
    public int getVideoWidth() {
        return Math.max(0, allocatedWidth);
    }

    /** Source frame height in pixels, or 0 until the first frame has been uploaded. */
    public int getVideoHeight() {
        return Math.max(0, allocatedHeight);
    }

    /**
     * Ends every receive thread and destroys every receiver, for a process that is exiting.
     *
     * A receiver owns threads inside libndi. On Linux and macOS {@code exit()} runs the library's
     * destructors while those threads are still going, and they then read what was just destroyed:
     * the game closed with a segmentation fault in libndi. Windows ends all other threads first, so
     * there the old rule (never destroy one) stays.
     *
     * Not for use during play: it blocks until the threads have left the runtime.
     *
     * @return false when a thread did not finish in time, so the runtime must not be touched further
     */
    static boolean closeForExit() {
        java.util.List<NdiStream> open = java.util.List.copyOf(ALIVE);
        for (NdiStream stream : open) {
            stream.running = false;
            stream.thread.interrupt();
        }
        long deadline = System.currentTimeMillis() + 2000;
        for (NdiStream stream : open) {
            try {
                stream.thread.join(Math.max(1, deadline - System.currentTimeMillis()));
            } catch (InterruptedException e) {
                return false;
            }
            if (stream.thread.isAlive()) {
                return false;
            }
        }
        DevolayReceiver receiver;
        while ((receiver = ABANDONED.poll()) != null) {
            closeQuietly(receiver);
        }
        return true;
    }

    void shutdown() {
        running = false;
        if (thread != null) {
            thread.interrupt();
        }
        int id = glId;
        ResourceLocation loc = textureLocation;
        glId = 0;
        textureLocation = null;
        allocatedWidth = -1;
        allocatedHeight = -1;
        if (id != 0) {
            RenderSystem.recordRenderCall(() -> {
                if (loc != null) {
                    // TextureManager owns the id once registered; release deletes it
                    Minecraft.getInstance().getTextureManager().release(loc);
                } else {
                    GlStateManager._deleteTexture(id);
                }
            });
        }
        int buffer = pbo;
        var copy = copying;
        pbo = 0;
        copying = null;
        if (buffer != 0) {
            RenderSystem.recordRenderCall(() -> {
                if (copy != null) {
                    try {
                        copy.get(); // it is writing into this buffer
                    } catch (Exception e) {
                        LOGGER.warn("[ndidisplays] copying a picture failed: {}", e.toString());
                    }
                }
                GL15C.glDeleteBuffers(buffer);
            });
        }
        // Frames someone still holds are freed by their last release().
        synchronized (frameLock) {
            closed = true;
            latest = null;
            for (Frame frame : frames) {
                if (frame.users == 0) {
                    MemoryUtil.memFree(frame.data);
                    frame.data = null;
                }
            }
            frames.clear();
        }
    }
}
