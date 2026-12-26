package dev.nano.ndidisplays.client;

import com.mojang.blaze3d.pipeline.MainTarget;
import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.platform.Window;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.logging.LogUtils;
import dev.nano.ndidisplays.NdiDisplays;
import dev.nano.ndidisplays.block.ActiveCamControllerBlockEntity;
import dev.nano.ndidisplays.block.NdiCameraBlockEntity;
import dev.nano.ndidisplays.entity.DroneEntity;
import dev.nano.ndidisplays.client.ndi.NdiManager;
import dev.nano.ndidisplays.block.CameraKind;
import dev.nano.ndidisplays.net.NetworkHandler;
import dev.nano.ndidisplays.net.UpdateCameraConfigPacket;
import it.unimi.dsi.fastutil.objects.ObjectArrayList;
import me.walkerknapp.devolay.DevolayFrameFourCCType;
import me.walkerknapp.devolay.DevolayFrameType;
import me.walkerknapp.devolay.DevolayMetadataFrame;
import me.walkerknapp.devolay.DevolaySender;
import me.walkerknapp.devolay.DevolayVideoFrame;
import net.minecraft.client.Camera;
import net.minecraft.client.CameraType;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.PostChain;
import com.mojang.blaze3d.systems.RenderSystem;
import org.joml.Matrix4f;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexFormat;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Marker;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ViewportEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.lwjgl.glfw.GLFW;
import org.lwjgl.opengl.GL11C;
import org.lwjgl.opengl.GL12C;
import org.lwjgl.opengl.GL15C;
import org.lwjgl.opengl.GL21C;
import org.lwjgl.opengl.GL30C;
import org.lwjgl.system.MemoryUtil;
import org.slf4j.Logger;

import java.nio.ByteBuffer;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Renders each active camera rig's viewpoint into an off-screen target and
 * broadcasts it as a real NDI video source.
 *
 * The world capture uses the same approach as SecurityCraft's frame feeds:
 * swap the main render target, point a dummy camera entity at the desired
 * view, call {@code gameRenderer.renderLevel}, restore everything. On top of
 * that, the LevelRenderer's chunk-grid centre fields are pinned during the
 * capture so the view area is never re-centred on the camera — this avoids
 * chunk rebuild storms. The visible chunk set, however, is then built for the
 * camera rather than taken from the player's occlusion graph, because a rig
 * that reused the player's set rendered the sky whenever the shot covered
 * terrain the operator's own view had never reached (see
 * {@link #cameraChunkStorage}).
 */
@Mod.EventBusSubscriber(modid = NdiDisplays.MODID, value = Dist.CLIENT)
public final class CameraFeedManager {

    private static final Logger LOGGER = LogUtils.getLogger();
    /**
     * Squared cutoff distance for cameras and drones, from the client config: past it a rig
     * neither renders nor keeps its sender warm. Unlimited disables the cutoff entirely.
     */
    private static double cameraRangeSqr() {
        if (dev.nano.ndidisplays.ClientConfig.CAMERA_RANGE_UNLIMITED.get()) {
            return Double.MAX_VALUE;
        }
        double r = dev.nano.ndidisplays.ClientConfig.CAMERA_RANGE.get();
        return r * r;
    }

    /** -Dndidisplays.debugCapture=true logs each rig's real capture geometry once. */
    private static final boolean DEBUG_GEOMETRY =
            Boolean.getBoolean("ndidisplays.debugCapture");

    /**
     * Hard override for rig captures per game frame; when set, adaptive budgeting is off.
     * Each capture is one extra world render, so this is a direct game-fps vs feed-fps trade.
     */
    private static final Integer CAPTURES_PER_FRAME_OVERRIDE =
            Integer.getInteger("ndidisplays.capturesPerFrame");
    /** Ceiling for the adaptive budget. */
    private static final int MAX_CAPTURES_PER_FRAME =
            Math.max(1, Integer.getInteger("ndidisplays.maxCapturesPerFrame", 4));
    /** The game framerate the adaptive budget protects. */
    private static final double TARGET_GAME_FPS =
            Double.parseDouble(System.getProperty("ndidisplays.targetGameFps", "50"));
    /** -Dndidisplays.perfLog=true reports capture cost and delivered feed rates. */
    private static final boolean PERF_LOG = Boolean.getBoolean("ndidisplays.perfLog");

    /**
     * -Dndidisplays.noCapture=true stops every rig capture while leaving NDI reception, screens and
     * senders alone. A bisection tool: if an artefact on the player's screen survives this, then no
     * capture is drawing it and the cause is elsewhere entirely.
     */
    private static final boolean NO_CAPTURE = Boolean.getBoolean("ndidisplays.noCapture");

    /** Stages already reported by the capture rebind below, so each logs once per session. */
    private static final java.util.Set<String> ESCAPED_STAGES =
            java.util.concurrent.ConcurrentHashMap.newKeySet();

    /**
     * Fraction of wall-clock time captures may consume in total. This is the game-fps vs
     * feed-fps dial: 0.5 means captures get at most half of real time, leaving the rest for
     * the player's own frames. Raise with -Dndidisplays.captureLoad if feeds matter more.
     */
    private static final double CAPTURE_LOAD =
            Double.parseDouble(System.getProperty("ndidisplays.captureLoad", "0.5"));
    /** Never starve a watched feed below this, even with many cameras live. */
    private static final double MIN_FEED_FPS = 5.0;

    /** Smoothed cost of one capture, in ms; drives the honest frame-rate cap below. */
    private static double captureMsAvg = 5.0;
    /** The same for the graphics card, which may need far longer than the game does to ask. */
    private static double captureGpuMsAvg;
    /** Watched feeds seen on the last pass, for dividing capture capacity between them. */
    private static int watchedCount = 1;
    /** Drones and Active Cams among them, counted while looking for the next one due. */
    private static int watchedFlying;
    /** Frames a second asked for by everything watched, all together. */
    private static int watchedFps;

    /**
     * The frame rate a single watched feed can actually be given right now.
     *
     * Declaring a rate we cannot sustain is what makes NDI receivers grade a source as
     * unreliable: seven cameras each promising 30 fps need 210 captures a second, and when
     * the renders cannot keep up every frame arrives late. Dividing the measured capture
     * capacity between the watched feeds instead means each one promises what it delivers,
     * which reads as a clean, smooth source — just at a lower rate.
     *
     * Derived from measured cost rather than achieved throughput on purpose: throughput
     * would feed back on itself and spiral down to the floor.
     */
    private static double sustainableFeedFps() {
        double capturesPerSecond = 1000.0 * CAPTURE_LOAD
                / Math.max(Math.max(captureMsAvg, captureGpuMsAvg), 0.1);
        return Math.max(MIN_FEED_FPS, capturesPerSecond / Math.max(1, watchedCount));
    }

    /** The rate this feed is both paced at and advertised as. */
    private static int effectiveFps(NdiCameraBlockEntity be) {
        return rateFor(be.getFps());
    }

    private static int rateFor(int wanted) {
        return Math.max(1, (int) Math.round(Math.min(wanted, sustainableFeedFps())));
    }

    // Adaptive capture budget: spend spare frame time on feed framerate, back off when
    // the game's own framerate is suffering.
    private static int adaptiveBudget = 1;
    private static double frameTimeAvg = 1.0 / 60.0;
    private static double lastTickTime;
    private static int budgetCooldown;
    /** The rigs gave up their turn to the handheld camera in the last frame. */
    private static boolean rigsWaited;
    // Perf telemetry
    private static int capturesThisSecond;
    private static double perfWindowStart;

    private static final Map<BlockPos, Feed> FEEDS = new ConcurrentHashMap<>();
    private static final Map<java.util.UUID, Feed> DRONE_FEEDS = new ConcurrentHashMap<>();
    private static final Map<BlockPos, Feed> ACTIVE_CAM_FEEDS = new ConcurrentHashMap<>();

    /**
     * One capture target per output resolution, keyed by packed width/height. Rigs can run
     * at different resolutions and captures round-robin between them, so a single shared
     * target would be destroyed and reallocated on every single captured frame. Bounded by
     * the number of resolution presets a rig can select.
     */
    private static final Map<Long, RenderTarget> CAPTURE_TARGETS = new HashMap<>();

    /**
     * Idle eviction for the target pool. A MainTarget is a full colour+depth framebuffer —
     * ~16 MB of VRAM at 1080p, ~66 MB at 4K — and entries used to live until logout, so every
     * resolution a session ever touched stayed allocated forever. Thirty seconds of disuse is
     * far past any capture cadence, and a re-created target costs one glTexImage on next use.
     */
    private static final double CAPTURE_TARGET_IDLE_SECONDS = 30.0;
    private static final Map<Long, Double> CAPTURE_TARGET_LAST_USED = new HashMap<>();
    private static double lastTargetSweep;

    /** Every capture goes through here so the pool knows what is still in use. */
    private static RenderTarget acquireCaptureTarget(int width, int height) {
        long key = ((long) width << 32) | height;
        CAPTURE_TARGET_LAST_USED.put(key, GLFW.glfwGetTime());
        return CAPTURE_TARGETS.computeIfAbsent(key, k -> new MainTarget(width, height));
    }

    /** Render thread, outside any capture: destroys pool entries nothing has used lately. */
    private static void sweepCaptureTargets(double now) {
        if (now - lastTargetSweep < 5.0 || CAPTURE_TARGETS.isEmpty()) {
            return;
        }
        lastTargetSweep = now;
        CAPTURE_TARGETS.entrySet().removeIf(entry -> {
            Double used = CAPTURE_TARGET_LAST_USED.get(entry.getKey());
            if (used != null && now - used <= CAPTURE_TARGET_IDLE_SECONDS) {
                return false;
            }
            entry.getValue().destroyBuffers();
            CAPTURE_TARGET_LAST_USED.remove(entry.getKey());
            return true;
        });
    }

    /** The target for the capture currently in progress; render thread only. */
    private static RenderTarget captureTarget;

    private static boolean capturing;
    private static final boolean EMBEDDIUM = net.minecraftforge.fml.ModList.get().isLoaded("embeddium")
            || net.minecraftforge.fml.ModList.get().isLoaded("rubidium");
    /** How far a camera looks: as far as the player's render distance goes. */
    private static final double ALL = 1.0E5;
    private static double captureFov = 70.0;

    // Shader-mode pacing. Every shader-mode capture is a full second render of the
    // pack's pipeline plus a synchronous GPU readback, so it must never run at the
    // rig's configured fps: captures are globally capped, and suspended entirely for
    // a grace period after the pack toggles while it compiles its programs.
    private static final double SHADER_CAPTURE_MAX_FPS = 10.0;
    private static final double SHADER_TOGGLE_GRACE_SECONDS = 3.0;
    /**
     * Cameras film under a shader pack too, through {@link #renderViewShaderMode}. Turn it off with
     * -Dndidisplays.shaderCapture=false if a pack cannot stand it: rigs then cut to black while a
     * pack is active, and only the handheld camera, which copies the player's view, stays on air.
     */
    private static final boolean SHADER_CAPTURE =
            !"false".equalsIgnoreCase(System.getProperty("ndidisplays.shaderCapture"));
    /** A shader pack is drawing a camera's view now, into buffers of its own. */
    private static boolean shaderPass;
    private static boolean lastShadersActive;
    private static double shaderGraceUntil;
    private static double lastShaderCapture;
    private static boolean shaderModeLogged;
    private static double lastFeedLumLog;
    private static double lastScreenLumLog;

    /** Copies finished pictures out of graphics memory and hands them to NDI. */
    private static final java.util.concurrent.ExecutorService SENDERS =
            java.util.concurrent.Executors.newFixedThreadPool(2, task -> {
                Thread thread = new Thread(task, "NDI-Send");
                thread.setDaemon(true);
                return thread;
            });

    /** One picture being copied out of the graphics card. */
    private static final class Readback {
        int pbo;
        int capacity;
        int width;
        int height;
        int fps;
        /** Passed once the graphics card has finished filling {@link #pbo}. */
        long fence;
        /** Timestamps round the capture, or 0 where the graphics card has no clock. */
        int startQuery;
        int endQuery;
        boolean wasTimed;

        void dropFence() {
            if (fence != 0L) {
                org.lwjgl.opengl.GL32C.glDeleteSync(fence);
                fence = 0L;
            }
        }

        void delete() {
            dropFence();
            if (pbo != 0) {
                GL15C.glDeleteBuffers(pbo);
                pbo = 0;
            }
            if (startQuery != 0) {
                GL15C.glDeleteQueries(startQuery);
                GL15C.glDeleteQueries(endQuery);
                startQuery = 0;
                endQuery = 0;
            }
        }
    }

    private static final class Feed {
        NdiCameraBlockEntity be;
        DevolaySender sender;
        String senderName;
        /** What the sender was asked to be called, before unsafe characters were taken out. */
        String wantedName;
        double nextDue;
        final CameraChunks chunks = new CameraChunks();
        int failures;
        int loggedGeometry;
        int framesCaptured;

        /**
         * This feed's own staging buffers, kept for the sender's whole lifetime.
         *
         * Two of them, alternating: frames are submitted with the ASYNC send, which
         * returns immediately and keeps reading the submitted buffer until the next
         * async call on the same sender — so the buffer being filled is never the one
         * NDI is still compressing. They must not be shared between feeds or resized
         * underneath a live sender; the sender is flushed (closed) before any resize.
         */
        final ByteBuffer[] sendBuffers = new ByteBuffer[2];
        int sendIndex;

        // --- NDI PTZ control state (PTZ rigs only) --------------------------
        /** Reused metadata frame for polling PTZ commands off this feed's sender. */
        DevolayMetadataFrame ptzMeta;
        /** Continuous-motion velocities from ntk_ptz_*_speed commands, -1..1. */
        float ptzPanSpeed;
        float ptzTiltSpeed;
        float ptzZoomSpeed;
        double ptzLastIntegrate;
        boolean ptzDirty;
        double ptzLastSent;
        /** Controller presets 0-9: {pan, tilt, fov}. Client-session only. */
        final float[][] ptzPresets = new float[10][];

        // --- async GPU readback --------------------------------------------
        /**
         * Pictures on their way from the graphics card to NDI. glReadPixels into a pixel buffer
         * returns at once, and the picture is sent some frames later, when the card has finished it.
         * With several buffers the next capture never has to wait for that; while all of them are
         * busy the feed skips its turn, so a card that cannot keep up is not given still more to do.
         */
        final Readback[] readbacks = new Readback[3];
        /** Filled or being filled by the graphics card, oldest first. */
        final java.util.ArrayDeque<Readback> queued = new java.util.ArrayDeque<>(3);
        /** Being copied out and handed to NDI on {@link #SENDERS}; stays mapped until that is done. */
        Readback sendingFrom;
        java.util.concurrent.Future<?> sending;
        /** The buffer whose capture is being timed, between its start and its readback. */
        Readback timed;

        boolean hasRoom() {
            return queued.size() + (sendingFrom == null ? 0 : 1) < readbacks.length;
        }

        /** A buffer nothing uses. Only with {@link #hasRoom}. */
        Readback freeReadback() {
            for (int i = 0; i < readbacks.length; i++) {
                if (readbacks[i] == null) {
                    readbacks[i] = new Readback();
                }
                if (readbacks[i] != sendingFrom && !queued.contains(readbacks[i])) {
                    return readbacks[i];
                }
            }
            throw new IllegalStateException("every readback buffer is in use");
        }

        /** Forgets pictures that have not been sent yet. */
        void dropQueued() {
            for (Readback readback : queued) {
                readback.dropFence();
            }
            queued.clear();
        }

        /** Nothing may touch the sender or its buffers while a frame is still being handed over. */
        void awaitSend() {
            if (sending == null) {
                return;
            }
            try {
                sending.get();
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            } catch (java.util.concurrent.ExecutionException e) {
                LOGGER.warn("[ndidisplays] sending a frame of '{}' failed: {}", senderName, e.getCause().toString());
            }
            sending = null;
            GL15C.glBindBuffer(GL21C.GL_PIXEL_PACK_BUFFER, sendingFrom.pbo);
            GL15C.glUnmapBuffer(GL21C.GL_PIXEL_PACK_BUFFER);
            GL15C.glBindBuffer(GL21C.GL_PIXEL_PACK_BUFFER, 0);
            sendingFrom = null;
        }

        // --- viewer gating ---------------------------------------------------
        /** Cached NDI receiver count; a rig with no viewers is not worth rendering. */
        int viewers;
        double viewersCheckedAt;
        /** Frames actually delivered in the current perf window (telemetry only). */
        int delivered;

        /** Set when this feed is a flying drone rather than a block rig. */
        DroneEntity drone;
        /** Set when this feed is an Active Cam gondola. */
        ActiveCamControllerBlockEntity activeCam;

        Feed(NdiCameraBlockEntity be) {
            this.be = be;
        }

        /**
         * The staging buffer for the NEXT frame, alternating between the pair. Sized
         * once per resolution; only ever reallocated while no sender is live (closing
         * the sender flushes any in-flight async frame first).
         */
        ByteBuffer stagingBuffer(int size) {
            sendIndex ^= 1;
            ByteBuffer buf = sendBuffers[sendIndex];
            if (buf == null || buf.capacity() < size) {
                // Only this slot is replaced, and no sender teardown is needed: an async
                // send retains just the most recently submitted buffer, which is the *other*
                // slot. This one was last submitted two sends ago, so NDI has finished with
                // it. Growing both slots (and closing the sender to be safe) used to drop
                // the source off the network for a moment on every resolution change.
                if (buf != null) {
                    MemoryUtil.memFree(buf);
                }
                buf = MemoryUtil.memAlloc(size);
                sendBuffers[sendIndex] = buf;
            }
            return buf;
        }

        void closeSender() {
            awaitSend();
            dropQueued();
            // The metadata frame's last buffer is owned by (and freed through) the sender,
            // so it must go first, while the sender is still alive.
            if (ptzMeta != null) {
                try {
                    ptzMeta.close();
                } catch (Throwable ignored) {
                }
                ptzMeta = null;
            }
            if (sender != null) {
                try {
                    sender.close();
                } catch (Throwable ignored) {
                }
                sender = null;
                senderName = null;
            }
        }

        /** Full teardown: the buffers are only safe to free once the sender is gone. */
        void release() {
            closeSender();
            for (int i = 0; i < sendBuffers.length; i++) {
                if (sendBuffers[i] != null) {
                    MemoryUtil.memFree(sendBuffers[i]);
                    sendBuffers[i] = null;
                }
            }
            timed = null;
            for (int i = 0; i < readbacks.length; i++) {
                if (readbacks[i] != null) {
                    readbacks[i].delete();
                    readbacks[i] = null;
                }
            }
        }
    }

    private CameraFeedManager() {
    }

    public static void registerDrone(DroneEntity drone) {
        DRONE_FEEDS.compute(drone.getUUID(), (id, old) -> {
            if (old != null) {
                old.drone = drone;
                return old;
            }
            Feed feed = new Feed(null);
            feed.drone = drone;
            return feed;
        });
    }

    public static void unregisterDrone(DroneEntity drone) {
        Feed feed = DRONE_FEEDS.remove(drone.getUUID());
        if (feed != null) {
            feed.release();
        }
    }

    public static void registerActiveCam(ActiveCamControllerBlockEntity be) {
        ACTIVE_CAM_FEEDS.compute(be.getBlockPos(), (pos, old) -> {
            if (old != null) {
                old.activeCam = be;
                return old;
            }
            Feed feed = new Feed(null);
            feed.activeCam = be;
            return feed;
        });
    }

    public static void unregisterActiveCam(ActiveCamControllerBlockEntity be) {
        Feed feed = ACTIVE_CAM_FEEDS.get(be.getBlockPos());
        if (feed == null || feed.activeCam != be) {
            return; // a newer controller already owns this position
        }
        ACTIVE_CAM_FEEDS.remove(be.getBlockPos());
        feed.release();
        ActiveCamClientState.remove(be.getBlockPos());
    }

    public static void register(NdiCameraBlockEntity be) {
        FEEDS.compute(be.getBlockPos(), (pos, old) -> {
            if (old != null) {
                old.be = be;
                return old;
            }
            return new Feed(be);
        });
    }

    public static void unregister(NdiCameraBlockEntity be) {
        Feed feed = FEEDS.get(be.getBlockPos());
        if (feed != null && feed.be == be) {
            FEEDS.remove(be.getBlockPos());
            feed.release();
        }
    }

    /** What a viewpoint outside this class keeps between its {@link #captureDepth} passes. */
    public static final class CameraView {
        private final CameraChunks chunks = new CameraChunks();
    }

    public static boolean isCapturing() {
        return capturing;
    }

    public static void captureDepth(NdiCameraBlockEntity.ViewState view, float fov, RenderTarget target) {
        captureDepth(view, fov, target, new CameraView(), ALL);
    }

    /**
     * Renders the world once from an arbitrary view into the caller's target — the projector
     * shadow-map pass. Reuses the whole capture pipeline (state save/restore, queue isolation,
     * chunk-graph pinning) by pointing its target elsewhere for one render. The caller reads the
     * target's DEPTH texture; the colour image is a by-product.
     *
     * @param seen  kept by the caller from one pass to the next
     * @param reach nothing further away than this many blocks is needed
     */
    public static void captureDepth(NdiCameraBlockEntity.ViewState view, float fov,
                                    RenderTarget target, CameraView seen, double reach) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.level == null || capturing || target == null || !inWorld(view.pos())) {
            return;
        }
        RenderTarget saved = captureTarget;
        captureTarget = target;
        try {
            renderView(mc, view, fov, seen.chunks, reach);
        } finally {
            captureTarget = saved;
        }
    }

    /**
     * NDI name of the rig currently being rendered into a capture target, or null.
     * Screens that display this source must not sample the live texture: that is
     * the video-feedback loop that paints black hatch across a wall fed by a drone.
     */
    private static String capturingSourceName;

    public static boolean isCapturingOwnSource(String sourceName) {
        if (capturingSourceName == null || sourceName == null) {
            return false;
        }
        return OWN_SOURCE.computeIfAbsent(sourceName, CameraFeedManager::namesCapturedSource);
    }

    /** Answers of {@link #isCapturingOwnSource} for this capture: every screen in shot asks, several times. */
    private static final Map<String, Boolean> OWN_SOURCE = new java.util.HashMap<>();

    private static boolean namesCapturedSource(String sourceName) {
        String wall = dev.nano.ndidisplays.client.ndi.NdiNames.safe(sourceName).trim();
        String live = capturingSourceName.trim();
        if (wall.isEmpty() || live.isEmpty()) {
            return false;
        }
        if (wall.equalsIgnoreCase(live)) {
            return true;
        }
        String wallKey = wall.toLowerCase(java.util.Locale.ROOT);
        String liveKey = live.toLowerCase(java.util.Locale.ROOT);
        return wallKey.contains(liveKey) || liveKey.contains(wallKey);
    }

    private static void beginCapturingSource(String sourceName) {
        OWN_SOURCE.clear();
        // As published: a wall showing this feed names it the way the network does.
        capturingSourceName = dev.nano.ndidisplays.client.ndi.NdiNames.safe(sourceName);
    }

    private static void endCapturingSource() {
        capturingSourceName = null;
    }

    /** Source names of all live in-game camera rigs, for direct selection in GUIs. */
    public static java.util.List<String> getLiveCameraNames() {
        java.util.List<String> names = new java.util.ArrayList<>();
        for (Feed feed : FEEDS.values()) {
            NdiCameraBlockEntity be = feed.be;
            if (!be.isRemoved() && be.isActive()) {
                names.add(be.getEffectiveSourceName());
            }
        }
        for (Feed feed : DRONE_FEEDS.values()) {
            DroneEntity drone = feed.drone;
            if (drone != null && drone.isAlive() && drone.isLive()) {
                names.add(drone.getEffectiveSourceName());
            }
        }
        for (Feed feed : ACTIVE_CAM_FEEDS.values()) {
            ActiveCamControllerBlockEntity cam = feed.activeCam;
            if (cam != null && !cam.isRemoved() && cam.isLive()) {
                names.add(cam.getEffectiveSourceName());
            }
        }
        names.sort(String::compareToIgnoreCase);
        return names;
    }

    /**
     * Drops only the feeds registered against a different level (or already removed):
     * the level-change cleanup. A blanket shutdown on level change raced the join —
     * block entities loading in the same tick registered first and were then wiped,
     * leaving their rigs off air until re-placed. Feeds of the level being entered
     * (registered by onLoad this very tick) are kept.
     */
    public static void purgeStale(net.minecraft.client.multiplayer.ClientLevel level) {
        FEEDS.entrySet().removeIf(entry -> {
            NdiCameraBlockEntity be = entry.getValue().be;
            if (be.isRemoved() || be.getLevel() != level) {
                entry.getValue().release();
                return true;
            }
            return false;
        });
        DRONE_FEEDS.entrySet().removeIf(entry -> {
            DroneEntity drone = entry.getValue().drone;
            if (drone == null || drone.isRemoved() || drone.level() != level) {
                entry.getValue().release();
                return true;
            }
            return false;
        });
        ACTIVE_CAM_FEEDS.entrySet().removeIf(entry -> {
            ActiveCamControllerBlockEntity cam = entry.getValue().activeCam;
            if (cam == null || cam.isRemoved() || cam.getLevel() != level) {
                entry.getValue().release();
                return true;
            }
            return false;
        });
        // Web terminals too. Server chunk swaps never call setRemoved on the old level's block
        // entities, so without this sweep a dimension change left each old terminal's Chromium
        // process running, its NDI feed publishing against a dead block entity, and — through the
        // retained block entity — the ENTIRE old dimension's chunk graph pinned in heap until
        // logout. Terminals in the new level re-register through their renderer next frame.
        WEB_TERMINALS.entrySet().removeIf(entry -> {
            dev.nano.ndidisplays.block.WebTerminalBlockEntity be = entry.getValue();
            if (be.isRemoved() || be.getLevel() != level) {
                Feed dead = WEB_FEEDS.remove(entry.getKey());
                if (dead != null) {
                    dead.release();
                }
                dev.nano.ndidisplays.client.web.WebBrowsers.close(entry.getKey());
                return true;
            }
            return false;
        });
        // Computers and switchers: same reasoning as web terminals above.
        COMPUTERS.entrySet().removeIf(entry -> {
            dev.nano.ndidisplays.block.ComputerBlockEntity be = entry.getValue();
            if (be.isRemoved() || be.getLevel() != level) {
                Feed dead = COMPUTER_FEEDS.remove(entry.getKey());
                if (dead != null) {
                    dead.release();
                }
                dev.nano.ndidisplays.client.computer.Computers.close(entry.getKey());
                return true;
            }
            return false;
        });
        SWITCHERS.entrySet().removeIf(entry -> {
            dev.nano.ndidisplays.block.SwitcherBlockEntity be = entry.getValue();
            if (be.isRemoved() || be.getLevel() != level) {
                Feed dead = SWITCHER_FEEDS.remove(entry.getKey());
                if (dead != null) {
                    dead.release();
                }
                return true;
            }
            return false;
        });
    }

    /**
     * Releases everything the capture path owns. Called when leaving a world, so the
     * framebuffers and native staging buffers are not kept for the rest of the process
     * (and are rebuilt on demand if another world is joined).
     */
    public static void shutdownAll() {
        FEEDS.values().forEach(Feed::release);
        FEEDS.clear();
        WEB_FEEDS.values().forEach(Feed::release);
        WEB_FEEDS.clear();
        WEB_TERMINALS.clear();
        COMPUTER_FEEDS.values().forEach(Feed::release);
        COMPUTER_FEEDS.clear();
        COMPUTERS.clear();
        SWITCHER_FEEDS.values().forEach(Feed::release);
        SWITCHER_FEEDS.clear();
        SWITCHERS.clear();
        dev.nano.ndidisplays.client.computer.Computers.closeAll();
        dev.nano.ndidisplays.client.web.WebBrowsers.closeAll();
        if (handheldFeed != null) {
            handheldFeed.release();
            handheldFeed = null;
        }
        DRONE_FEEDS.values().forEach(Feed::release);
        DRONE_FEEDS.clear();
        ACTIVE_CAM_FEEDS.values().forEach(Feed::release);
        ACTIVE_CAM_FEEDS.clear();
        CAPTURE_TARGETS.values().forEach(RenderTarget::destroyBuffers);
        CAPTURE_TARGETS.clear();
        CAPTURE_TARGET_LAST_USED.clear();
        captureTarget = null;
        dev.nano.ndidisplays.compat.ShaderHistory.release();
        dropShoulderFrame();
    }

    /** Zoom for the capture pass: overrides the FOV while our view renders. */
    @SubscribeEvent
    public static void onComputeFov(ViewportEvent.ComputeFov event) {
        if (capturing) {
            event.setFOV(captureFov);
        }
    }

    /** Set for one probed capture per feed; the stage probe below logs the GL viewport. */
    private static boolean probeViewport;

    /**
     * Diagnostic: entities in captures render displaced by a constant screen-space offset
     * that tracks the real window size — the signature of something rebinding a
     * window-sized viewport mid-renderLevel. This logs the actual GL viewport at each
     * render stage of a probed capture to pinpoint the stage where it flips.
     */
    @SubscribeEvent
    public static void onRenderStage(net.minecraftforge.client.event.RenderLevelStageEvent event) {
        if (!capturing) {
            healPlayerFrame(event);
            return;
        }
        // The pack draws the stages into buffers of its own and rightly has those bound.
        if (shaderPass) {
            return;
        }
        // Keep the nested render inside its own framebuffer. Post-processing mods hook these same
        // stage checkpoints and bind their own targets — Shimmer's post target copies from "main",
        // which during a capture IS the camera's buffer, and it does not restore the binding. Left
        // alone, everything from that point on (entities, block entities, particles) lands in the
        // stranger's buffer instead of the feed, and is composited over the player's frame later.
        // Vanilla rebinds main at these same checkpoints after its own target work; this is the
        // off-screen equivalent. The once-per-stage log stays: community modpacks will pair this
        // with post pipelines we have never seen, and the stage name is the first thing a bug
        // report needs.
        RenderTarget expected = captureTarget;
        if (expected != null
                && GL11C.glGetInteger(GL30C.GL_DRAW_FRAMEBUFFER_BINDING) != expected.frameBufferId) {
            if (ESCAPED_STAGES.size() < 8 && ESCAPED_STAGES.add(String.valueOf(event.getStage()))) {
                LOGGER.info("[ndidisplays] a mod re-bound the framebuffer during a camera capture"
                        + " (stage {}); rebinding the capture target", event.getStage());
            }
            expected.bindWrite(true);
        }
        // Fixture beams, drawn into the capture at the point Theatrical would have drawn them.
        // Its own drain sits behind a mixin after the tripwire layer that an off-screen pass never
        // reaches (see TheatricalLazyQueue.drain), so without this a feed shows moving lights with
        // no beams at all — and the queue then spills into the player's frame.
        if (event.getStage() == net.minecraftforge.client.event.RenderLevelStageEvent.Stage.AFTER_TRIPWIRE_BLOCKS
                && dev.nano.ndidisplays.compat.theatrical.TheatricalCompat.LOADED) {
            dev.nano.ndidisplays.compat.theatrical.TheatricalLazyQueue.drain(
                    Minecraft.getInstance().gameRenderer.getMainCamera(),
                    event.getPoseStack(),
                    Minecraft.getInstance().renderBuffers().bufferSource(),
                    event.getPartialTick());
        }
        if (!probeViewport) {
            return;
        }
        int[] vp = new int[4];
        GL11C.glGetIntegerv(GL11C.GL_VIEWPORT, vp);
        LOGGER.info("[ndidisplays] stage {} viewport {},{} {}x{} boundDrawFbo={}",
                event.getStage(), vp[0], vp[1], vp[2], vp[3],
                GL11C.glGetInteger(GL30C.GL_DRAW_FRAMEBUFFER_BINDING));
    }

    /** The model-view matrix block entities were drawn with in the level pass now running. */
    private static final org.joml.Matrix4f LEVEL_VIEW = new org.joml.Matrix4f();
    private static boolean levelViewKnown;

    /**
     * Draws what is still batched while the level pass that batched it is running.
     *
     * Oculus swaps the shared buffer source for one of its own between the start and end of
     * LevelRenderer.renderLevel, shader pack or not, and that one ignores endBatch(RenderType).
     * Concert Stage draws its fixtures' lens faces last, at the weather stage, with exactly that
     * call: they stayed in Oculus' buffer with the rig camera's pose baked in and came out in the
     * player's next frame, glowing discs in the sky far from any fixture. The endBatch() after a
     * capture cannot reach them, because by then the normal buffer source is back. The player's
     * own frames are drained too, or their lenses would turn up in the next capture instead.
     *
     * Lowest priority, so it runs after every other mod has drawn at this stage.
     */
    @SubscribeEvent(priority = net.minecraftforge.eventbus.api.EventPriority.LOWEST)
    public static void drainLevelBatches(net.minecraftforge.client.event.RenderLevelStageEvent event) {
        var stage = event.getStage();
        boolean blockEntities =
                stage == net.minecraftforge.client.event.RenderLevelStageEvent.Stage.AFTER_BLOCK_ENTITIES;
        if (!blockEntities
                && stage != net.minecraftforge.client.event.RenderLevelStageEvent.Stage.AFTER_WEATHER) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        // A shader pack owns the order things are drawn in, and another mod's camera its own buffers.
        if (!capturing && System.nanoTime() - healUntil >= 0L
                || event.getCamera() != mc.gameRenderer.getMainCamera()
                || dev.nano.ndidisplays.client.render.ShaderPackCompat.shaderPackActive()) {
            levelViewKnown = false;
            return;
        }
        if (blockEntities) {
            LEVEL_VIEW.set(RenderSystem.getModelViewMatrix());
            levelViewKnown = true;
            return;
        }
        if (!levelViewKnown) {
            return;
        }
        levelViewKnown = false;
        PoseStack modelView = RenderSystem.getModelViewStack();
        modelView.pushPose();
        modelView.setIdentity();
        modelView.mulPoseMatrix(LEVEL_VIEW);
        RenderSystem.applyModelViewMatrix();
        try {
            mc.renderBuffers().bufferSource().endBatch();
        } finally {
            modelView.popPose();
            RenderSystem.applyModelViewMatrix();
        }
    }

    private static final java.util.Set<String> HEALED_STAGES = new java.util.HashSet<>();
    /**
     * Until when the player's frames are checked: a while after each capture. Asking the driver for
     * its state makes it finish what it was doing, so frames no capture can have disturbed are spared.
     */
    private static long healUntil;
    private static final long HEAL_NANOS = 2_000_000_000L;
    private static final int[] VIEWPORT = new int[4];

    /**
     * The player's own frame, guarded the same way captures are.
     *
     * Post-processing mods size their scratch targets to "main", and during a capture main IS the
     * camera's 1920x1080 buffer. Back in the player's frame those targets are still capture-sized;
     * a mod that binds one at a stage checkpoint and then rebinds main WITHOUT resetting the
     * viewport leaves the GL viewport at capture size for everything drawn afterwards. Terrain
     * and entities are already down by then and look right, but the hand, and lights other mods
     * draw late (Theatrical's fixture glows), land displaced and scaled by the window/capture size
     * ratio — invisible on a 1080p window, obvious on a small one. Vanilla never resets the
     * viewport between stages because nothing in vanilla changes it. This does: whenever the
     * viewport or the draw framebuffer differs from the real main target at a checkpoint, both
     * are put back. Skipped under a shader pack, which owns its own framebuffers mid-frame.
     */
    private static void healPlayerFrame(net.minecraftforge.client.event.RenderLevelStageEvent event) {
        if (System.nanoTime() - healUntil >= 0L) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null
                || dev.nano.ndidisplays.client.render.ShaderPackCompat.shaderPackActive()) {
            return;
        }
        // Only the player's own frame. Mods with in-world cameras (Concert Stage) post these same
        // stages while drawing into a target of their own: "healing" that one moved the rest of
        // their camera's picture, entities and the player's body included, onto the game window.
        if (event.getCamera() != mc.gameRenderer.getMainCamera()) {
            return;
        }
        RenderTarget main = mc.getMainRenderTarget();
        if (main == null) {
            return;
        }
        int[] vp = VIEWPORT;
        GL11C.glGetIntegerv(GL11C.GL_VIEWPORT, vp);
        boolean fboWrong = GL11C.glGetInteger(GL30C.GL_DRAW_FRAMEBUFFER_BINDING) != main.frameBufferId;
        boolean viewportWrong = vp[0] != 0 || vp[1] != 0 || vp[2] != main.width || vp[3] != main.height;
        if (!fboWrong && !viewportWrong) {
            return;
        }
        healUntil = System.nanoTime() + HEAL_NANOS;
        if (HEALED_STAGES.size() < 8 && HEALED_STAGES.add(String.valueOf(event.getStage()))) {
            LOGGER.info("[ndidisplays] player frame left with {} at stage {} (viewport {}x{},"
                            + " main {}x{}); restoring the main target",
                    fboWrong ? "a foreign framebuffer" : "a foreign viewport", event.getStage(),
                    vp[2], vp[3], main.width, main.height);
        }
        if (fboWrong) {
            main.bindWrite(true);
        } else {
            RenderSystem.viewport(0, 0, main.width, main.height);
        }
    }

    /**
     * Partial tick of the frame being rendered, for aiming captures.
     *
     * Rig motion is a function of time, so sampling it with a fixed partial tick pins the
     * camera to whole game ticks: the pose would only change 20 times a second however fast
     * the feed runs, and a travelling dolly or sweeping jib visibly steps. The player's own
     * view never showed this because the block renderer is handed the real partial tick.
     */
    private static float framePartialTick = 1.0F;

    @SubscribeEvent
    public static void onRenderTick(TickEvent.RenderTickEvent event) {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        framePartialTick = event.renderTickTime;
        if (player == null || mc.level == null || !NdiManager.isAvailable()) {
            return;
        }

        // Capture timing depends on the pipeline. Vanilla mode captures AFTER the frame
        // (Phase.END) into an off-screen target. Shader mode cannot do that — the pack
        // owns the pipeline and its buffers — so it captures BEFORE the frame
        // (Phase.START): the rig view renders through the pack's full pipeline into the
        // real main target at window size, is read back, and the player's own frame then
        // renders over it. The player never sees the capture; the feed gets the pack's
        // full visuals.
        boolean shaders = dev.nano.ndidisplays.client.render.ShaderPackCompat.shaderPackActive();
        // ALL captures run at Phase.START, before the frame's clear — not just shader mode.
        //
        // They used to run at Phase.END, which sits after the player's finished frame is in the
        // main target and just before Minecraft blits it to the window. Some pass in the modded
        // pipeline (unidentified: framebuffer restore, Theatrical's queue, Shimmer's queues,
        // chain AND bloom copies were each isolated with no effect) can smear the capture's
        // image onto that finished frame, which the blit then faithfully shows: an intermittent,
        // screen-locked, alpha-ghosted copy of the camera view. Running before the clear makes
        // the entire class of leak harmless — whatever a capture scribbles is erased before the
        // player's frame renders. The feed still shows the same tick's world; the only cost is
        // that a feed frame is produced at the top of the next render frame instead of the tail
        // of this one.
        if (event.phase != TickEvent.Phase.START) {
            return;
        }

        // Only the broadcast host publishes rigs. Everyone else's walls still receive, so a
        // server full of players sees the same feeds without each machine rendering its own
        // duplicate copy of every camera.
        if (NO_CAPTURE) {
            return;
        }
        if (!dev.nano.ndidisplays.client.ndi.NdiHost.shouldBroadcast()) {
            if (!FEEDS.isEmpty()) {
                FEEDS.values().forEach(Feed::release);
                // Drop them too, or the released feeds are re-released every frame and
                // their names keep appearing as pickable sources that no longer exist.
                FEEDS.clear();
            }
            if (!DRONE_FEEDS.isEmpty()) {
                DRONE_FEEDS.values().forEach(Feed::release);
                DRONE_FEEDS.clear();
            }
            if (!ACTIVE_CAM_FEEDS.isEmpty()) {
                ACTIVE_CAM_FEEDS.values().forEach(Feed::release);
                ACTIVE_CAM_FEEDS.clear();
            }
            // Web terminals and the handheld broadcast from this path too, so a host handover
            // must take them off air the same way — otherwise their senders and native staging
            // buffers survive as ghost sources the network can still see. The browsers stay:
            // pages are in-world visuals, independent of who broadcasts.
            if (!WEB_FEEDS.isEmpty()) {
                WEB_FEEDS.values().forEach(Feed::release);
                WEB_FEEDS.clear();
            }
            if (!COMPUTER_FEEDS.isEmpty()) {
                COMPUTER_FEEDS.values().forEach(Feed::release);
                COMPUTER_FEEDS.clear();
            }
            if (!SWITCHER_FEEDS.isEmpty()) {
                SWITCHER_FEEDS.values().forEach(Feed::release);
                SWITCHER_FEEDS.clear();
            }
            if (handheldFeed != null) {
                handheldFeed.release();
                handheldFeed = null;
            }
            // Still sweep the target pool: a client that just stopped being the broadcast host
            // is exactly the one holding framebuffers nothing will use again.
            sweepCaptureTargets(GLFW.glfwGetTime());
            return;
        }

        double now = GLFW.glfwGetTime();
        sendFinished();
        sweepCaptureTargets(now);
        if (shaders != lastShadersActive) {
            lastShadersActive = shaders;
            shaderGraceUntil = now + SHADER_TOGGLE_GRACE_SECONDS;
            shaderModeLogged = false;
            dev.nano.ndidisplays.compat.ShaderHistory.release();
            if (shaders && !SHADER_CAPTURE) {
                // Rigs go cleanly off air instead of freezing on a stale frame.
                LOGGER.info("[ndidisplays] shader pack active — rig capture paused (handheld"
                        + " and NDI reception keep working)");
                for (Feed feed : FEEDS.values()) {
                    if (feed.sender != null) {
                        sendBlackFrame(feed);
                    }
                }
            }
        }
        if (shaders) {
            if (!SHADER_CAPTURE || now < shaderGraceUntil
                    || now - lastShaderCapture < 1.0 / SHADER_CAPTURE_MAX_FPS) {
                return;
            }
            if (!shaderModeLogged) {
                shaderModeLogged = true;
                LOGGER.info("[ndidisplays] shader pack active, cameras film through it at up to"
                        + " {} pictures a second in all", (int) SHADER_CAPTURE_MAX_FPS);
            }
        }
        // Frame-time tracking for the adaptive budget below.
        if (lastTickTime > 0.0) {
            double dt = now - lastTickTime;
            if (dt > 0.0 && dt < 0.5) {
                frameTimeAvg += (dt - frameTimeAvg) * 0.1;
            }
        }
        lastTickTime = now;

        // Web terminals first, and outside the rigs' budget. Publishing a page is a texture
        // blit plus a readback — no nested world render — so it neither competes with the rigs
        // for that budget nor is affected by a shader pack replacing the world pipeline.
        tickWebTerminals(now);
        tickComputers(now);
        tickSwitchers(now);

        // The handheld camera keeps the one-capture-per-frame budget: when it captured
        // this frame, the block rigs wait for the next one, but not for two in a row: a handheld
        // as fast as the game would keep them dark for good. Under shaders the handheld
        // is served by the RenderGuiEvent screen copy instead.
        boolean handheldFilmed = !shaders && tickHandheld(mc, player, now);
        if (handheldFilmed && !rigsWaited) {
            rigsWaited = true;
            return;
        }
        rigsWaited = false;
        // Drones are scheduled inside the budget loop below, against the rigs, so a live
        // 60 fps drone shares the frame's capture slots instead of taking every one of them.
        if (FEEDS.isEmpty() && DRONE_FEEDS.isEmpty() && ACTIVE_CAM_FEEDS.isEmpty()) {
            return;
        }

        // Housekeeping: PTZ polling, and bring every active in-range rig's sender online
        // so it is discoverable and can report viewers — without rendering anything yet.
        for (Feed feed : FEEDS.values()) {
            NdiCameraBlockEntity be = feed.be;
            if (be.isRemoved() || !be.isActive()) {
                feed.closeSender();
                continue;
            }
            pollPtzControl(feed, now);
            if (be.getBlockPos().distToCenterSqr(player.position())
                    <= cameraRangeSqr()) {
                ensureSender(feed, be.getEffectiveSourceName(), be.getKind() == CameraKind.PTZ,
                        be.getWidth(), be.getHeight(), be.getFps());
            }
        }

        // Adaptive budget: each capture is one extra world render, so spend spare frame
        // time on feed framerate and back off when the game's own framerate suffers.
        // Shader mode stays at one — each of those is a full shader-pack render.
        if (--budgetCooldown <= 0) {
            budgetCooldown = 20;
            double target = 1.0 / TARGET_GAME_FPS;
            if (frameTimeAvg < target * 0.85 && adaptiveBudget < MAX_CAPTURES_PER_FRAME) {
                adaptiveBudget++;
            } else if (frameTimeAvg > target && adaptiveBudget > 1) {
                adaptiveBudget--;
            }
        }
        int budget = shaders || handheldFilmed ? 1
                : (CAPTURES_PER_FRAME_OVERRIDE != null
                        ? Math.max(1, CAPTURES_PER_FRAME_OVERRIDE) : adaptiveBudget);

        // Several cameras due at once are taken one to a frame while there are frames enough for
        // all of them: four in one frame is a stutter, one in each of four is not felt.
        double perFrame = Math.min(watchedCount * (double) sustainableFeedFps(), watchedFps) * frameTimeAvg;
        budget = Math.max(1, Math.min(budget, (int) Math.ceil(perFrame * 1.25)));

        for (int slot = 0; slot < budget; slot++) {
            Feed due = null;
            int watched = 0;
            watchedFps = 0;
            for (Feed feed : FEEDS.values()) {
                NdiCameraBlockEntity be = feed.be;
                if (be.isRemoved() || !be.isActive()) {
                    continue;
                }
                if (be.getBlockPos().distToCenterSqr(player.position()) > cameraRangeSqr()) {
                    continue;
                }
                // The core of multi-camera performance: only rigs someone is subscribed to
                // cost a render. Placed-but-unwatched rigs are free.
                if (!hasViewers(feed, now)) {
                    feed.nextDue = now; // no burst when a viewer subscribes
                    continue;
                }
                watched++;
                watchedFps += be.getFps();
                if (now >= feed.nextDue && feed.hasRoom() && (due == null || feed.nextDue < due.nextDue)) {
                    due = feed;
                }
            }
            // Drones compete for the same slot: the most-overdue of either population wins, so
            // one fast drone shares the budget with the rigs instead of starving them.
            watchedFlying = 0;
            Feed dueDrone = findDueDrone(player, now);
            Feed dueActive = findDueActiveCam(player, now);
            // Capture capacity is shared between watched feeds, so the per-feed rate cap
            // depends on how many there are.
            watchedCount = Math.max(1, watched + watchedFlying);
            double rigAt = due == null ? Double.POSITIVE_INFINITY : due.nextDue;
            double droneAt = dueDrone == null ? Double.POSITIVE_INFINITY : dueDrone.nextDue;
            double camAt = dueActive == null ? Double.POSITIVE_INFINITY : dueActive.nextDue;
            if (dueActive != null && camAt <= droneAt && camAt <= rigAt) {
                long camT0 = System.nanoTime();
                captureActiveCam(mc, dueActive, now);
                capturesThisSecond++;
                captureMsAvg += ((System.nanoTime() - camT0) / 1_000_000.0 - captureMsAvg) * 0.1;
                continue;
            }
            if (dueDrone != null && droneAt <= rigAt) {
                long droneT0 = System.nanoTime();
                captureDrone(mc, dueDrone, now);
                capturesThisSecond++;
                captureMsAvg += ((System.nanoTime() - droneT0) / 1_000_000.0 - captureMsAvg) * 0.1;
                continue;
            }
            if (due == null) {
                break;
            }
            // Advance on the ideal cadence grid rather than from "now", so delivery is
            // evenly spaced — receivers judge jitter, not just average rate. Resync when
            // we have fallen more than a frame behind instead of bursting to catch up.
            double period = 1.0 / effectiveFps(due.be);
            due.nextDue += period;
            if (due.nextDue < now - period) {
                due.nextDue = now + period;
            }

            try {
                // Always timed: the measured cost is what the frame-rate cap is derived from.
                long t0 = System.nanoTime();
                if (shaders) {
                    captureAndSendShaderMode(mc, due, due.be.getEffectiveSourceName(),
                            due.be.getViewState(framePartialTick), due.be.getFov(), due.be.getFps(),
                            due.be.getKind() == CameraKind.PTZ, now);
                } else {
                    captureAndSend(mc, due);
                }
                due.failures = 0;
                due.delivered++;
                capturesThisSecond++;
                double ms = (System.nanoTime() - t0) / 1_000_000.0;
                captureMsAvg += (ms - captureMsAvg) * 0.1;
            } catch (Throwable t) {
                due.failures++;
                due.nextDue = now + 5.0; // back off, then retry
                if (due.failures == 1) {
                    LOGGER.error("[ndidisplays] camera capture failed at {} (will retry)", due.be.getBlockPos(), t);
                } else {
                    LOGGER.warn("[ndidisplays] camera capture failed at {} ({}x): {}",
                            due.be.getBlockPos(), due.failures, t.toString());
                }
                if (due.failures >= 20) {
                    LOGGER.error("[ndidisplays] camera at {} keeps failing, disabling feed", due.be.getBlockPos());
                    FEEDS.remove(due.be.getBlockPos());
                    due.release();
                }
            }
        }

        if (PERF_LOG && now - perfWindowStart >= 5.0) {
            double window = now - perfWindowStart;
            perfWindowStart = now;
            StringBuilder perFeed = new StringBuilder();
            for (Feed feed : FEEDS.values()) {
                if (feed.delivered > 0) {
                    perFeed.append(String.format("%s=%.1ffps(%dv) ",
                            feed.senderName, feed.delivered / window, feed.viewers));
                }
                feed.delivered = 0;
            }
            LOGGER.info("[ndidisplays] perf: game {} fps | capture {} ms, graphics card {} ms | budget {}/frame"
                            + " | {} captures/s | cap {} fps/feed | {}",
                    String.format("%.0f", 1.0 / Math.max(frameTimeAvg, 1e-4)),
                    String.format("%.1f", captureMsAvg), String.format("%.1f", captureGpuMsAvg), budget,
                    String.format("%.0f", capturesThisSecond / window),
                    String.format("%.0f", sustainableFeedFps()),
                    perFeed.length() == 0 ? "no watched rigs" : perFeed.toString().trim());
            capturesThisSecond = 0;
        }
    }

    // --- handheld camera -----------------------------------------------------
    //
    // A camera item rather than a rig: while the local player holds it (either hand),
    // their own first-person view is broadcast as "MC Handheld <player>", with a touch
    // of operator wobble so it reads as a shoulder camera rather than a locked-off shot.

    /** Eye offset ahead of the player's face, so the operator's own head is not in shot. */
    private static final double HANDHELD_FORWARD = 0.40;

    private static Feed handheldFeed;
    private static double handheldDue;
    private static final int FINDER_FPS = 15;
    private static final int FINDER_WIDTH = 640;
    /**
     * When the handheld sender may be torn down. Scrolling the hotbar past the camera used
     * to destroy and recreate the NDI source on every flick, which drops receivers and spams
     * the log; a short grace period keeps the source alive across incidental switches.
     */
    private static double handheldKeepUntil;
    private static final double HANDHELD_GRACE_SECONDS = 5.0;

    private static boolean holdingHandheld(LocalPlayer player) {
        // Named per player, so it never duplicates across clients and has its own switch —
        // several roving operators can each carry one on a server.
        return dev.nano.ndidisplays.client.ndi.NdiHost.shouldBroadcastHandheld()
                && (player.getMainHandItem().is(NdiDisplays.HANDHELD_CAMERA_ITEM.get())
                    || player.getOffhandItem().is(NdiDisplays.HANDHELD_CAMERA_ITEM.get())
                    || (wearingShoulderRig(player)
                        && dev.nano.ndidisplays.item.ShoulderCameraItem.live(wornRig(player))));
    }

    private static net.minecraft.world.item.ItemStack wornRig(LocalPlayer player) {
        return player.getItemBySlot(net.minecraft.world.entity.EquipmentSlot.CHEST);
    }

    // The shoulder rig carries its own feed settings on the stack, like a block camera's config;
    // the handheld's are its holder's, in the client config.

    private static int operatorFps(LocalPlayer player) {
        return wearingShoulderRig(player)
                ? dev.nano.ndidisplays.item.ShoulderCameraItem.fps(wornRig(player))
                : dev.nano.ndidisplays.ClientConfig.HANDHELD_FPS.get();
    }

    private static int operatorWidth(LocalPlayer player) {
        return wearingShoulderRig(player)
                ? dev.nano.ndidisplays.item.ShoulderCameraItem.width(wornRig(player))
                : NdiCameraBlockEntity.RES_W[dev.nano.ndidisplays.ClientConfig.HANDHELD_RESOLUTION.get()];
    }

    private static int operatorHeight(LocalPlayer player) {
        return wearingShoulderRig(player)
                ? dev.nano.ndidisplays.item.ShoulderCameraItem.height(wornRig(player))
                : NdiCameraBlockEntity.RES_H[dev.nano.ndidisplays.ClientConfig.HANDHELD_RESOLUTION.get()];
    }

    /**
     * The shoulder rig broadcasts while worn, which is its whole reason to exist over the
     * handheld: the operator keeps both hands free. It shares the handheld's capture path —
     * the feed is the player's own view either way — and its switch, so one config option
     * covers every camera an operator carries.
     */
    private static boolean wearingShoulderRig(LocalPlayer player) {
        return player.getItemBySlot(net.minecraft.world.entity.EquipmentSlot.CHEST)
                .is(NdiDisplays.SHOULDER_CAMERA_ITEM.get());
    }

    /**
     * Source name for the operator's own feed. A worn rig and a held camera are different kit
     * and a director needs to tell them apart on the network, so they advertise separately.
     */
    private static String operatorFeedName(LocalPlayer player) {
        String who = player.getGameProfile().getName();
        if (wearingShoulderRig(player)) {
            String custom = dev.nano.ndidisplays.item.ShoulderCameraItem.source(wornRig(player)).trim();
            return custom.isEmpty() ? "MC Shoulder " + who : custom;
        }
        return "MC Handheld " + who;
    }

    /**
     * Shader-pack path for the handheld camera: no nested world render is possible under a
     * pack's pipeline, but the handheld's feed IS the player's view — so it copies the
     * already-composited frame (fully shaded, pre-HUD) straight off the main framebuffer.
     * The one camera that keeps broadcasting with shaders on, with the pack's visuals.
     */
    @SubscribeEvent
    public static void onRenderGui(net.minecraftforge.client.event.RenderGuiEvent.Pre event) {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        if (player == null || mc.level == null || !NdiManager.isAvailable()
                || !dev.nano.ndidisplays.client.render.ShaderPackCompat.shaderPackActive()) {
            return;
        }

        // Diagnostic counterpart to the feed probe: the PLAYER's frame, sampled after the
        // world render and before the HUD. Together the two log lines pinpoint where a
        // black screen originates (capture, player frame, or the final window blit).
        double lumNow = GLFW.glfwGetTime();
        if (lumNow - lastShaderCapture < 1.0 && lumNow - lastScreenLumLog > 2.0) {
            lastScreenLumLog = lumNow;
            try {
                RenderTarget main = mc.getMainRenderTarget();
                int w = 32;
                int h = 32;
                ByteBuffer probe = MemoryUtil.memAlloc(w * h * 4);
                GlStateManager._glBindFramebuffer(GL30C.GL_READ_FRAMEBUFFER, main.frameBufferId);
                // All four pack parameters, not just alignment: a non-zero ROW_LENGTH or
                // SKIP_* inherited from other code would make glReadPixels write beyond
                // this allocation, corrupting the heap rather than just misreading.
                GL11C.glPixelStorei(GL11C.GL_PACK_ROW_LENGTH, 0);
                GL11C.glPixelStorei(GL11C.GL_PACK_SKIP_ROWS, 0);
                GL11C.glPixelStorei(GL11C.GL_PACK_SKIP_PIXELS, 0);
                GL11C.glPixelStorei(GL11C.GL_PACK_ALIGNMENT, 4);
                GL15C.glBindBuffer(GL21C.GL_PIXEL_PACK_BUFFER, 0);
                GL11C.glReadPixels(Math.max(0, main.viewWidth / 2 - w / 2),
                        Math.max(0, main.viewHeight / 2 - h / 2), w, h,
                        GL12C.GL_BGRA, GL11C.GL_UNSIGNED_BYTE, probe);
                GlStateManager._glBindFramebuffer(GL30C.GL_READ_FRAMEBUFFER, 0);
                long sum = 0;
                for (int i = 0; i < w * h * 4; i += 4) {
                    sum += (probe.get(i) & 0xFF) + (probe.get(i + 1) & 0xFF) + (probe.get(i + 2) & 0xFF);
                }
                MemoryUtil.memFree(probe);
                LOGGER.info("[ndidisplays] shader-mode PLAYER frame avg luminance {}/255",
                        sum / (w * h * 3));
            } catch (Throwable ignored) {
            }
        }
        if (!holdingHandheld(player)) {
            if (handheldFeed != null && GLFW.glfwGetTime() > handheldKeepUntil) {
                handheldFeed.release();
                handheldFeed = null;
            }
            return;
        }
        handheldKeepUntil = GLFW.glfwGetTime() + HANDHELD_GRACE_SECONDS;
        double now = GLFW.glfwGetTime();
        if (now < handheldDue || handheldFeed != null && !handheldFeed.hasRoom()) {
            return;
        }
        handheldDue = now + 1.0 / operatorFps(player);
        if (handheldFeed == null) {
            handheldFeed = new Feed(null);
        }
        try {
            RenderTarget main = mc.getMainRenderTarget();
            captureTarget = main;
            readAndSend(handheldFeed, operatorFeedName(player),
                    operatorFps(player), false, main.viewWidth, main.viewHeight);
        } catch (Throwable t) {
            LOGGER.warn("[ndidisplays] handheld screen copy failed: {}", t.toString());
            handheldDue = now + 2.0;
        }
    }

    /** @return true when a handheld frame was captured (consuming this frame's budget) */
    private static boolean tickHandheld(Minecraft mc, LocalPlayer player, double now) {
        boolean holding = holdingHandheld(player);
        if (!holding) {
            if (handheldFeed != null) {
                handheldFeed.release();
                handheldFeed = null;
            }
            return false;
        }
        if (handheldFeed == null) {
            handheldFeed = new Feed(null);
        }
        ensureSender(handheldFeed, operatorFeedName(player), false, operatorWidth(player), operatorHeight(player),
                operatorFps(player));
        boolean watched = hasViewers(handheldFeed, now);
        if (now < handheldDue || watched && !handheldFeed.hasRoom()) {
            return false;
        }
        // Nobody receiving it leaves only the little monitor on the camera itself, which has to
        // look alive but not more than that.
        boolean finderOnly = !watched && !ShoulderOperatorMode.active();
        handheldDue = now + 1.0 / (finderOnly ? Math.min(operatorFps(player), FINDER_FPS) : operatorFps(player));
        int width = operatorWidth(player);
        int height = operatorHeight(player);
        if (finderOnly && width > FINDER_WIDTH) {
            height = Math.max(1, height * FINDER_WIDTH / width);
            width = FINDER_WIDTH;
        }
        try {
            captureTarget = acquireCaptureTarget(width, height);
            // Operator wobble: two incommensurate sines per axis so it never loops visibly.
            float wobbleYaw = (float) (Math.sin(now * 1.7) * 0.5 + Math.sin(now * 4.3) * 0.2);
            float wobblePitch = (float) (Math.sin(now * 2.1 + 1.0) * 0.4 + Math.sin(now * 5.7) * 0.15);
            NdiCameraBlockEntity.ViewState view;
            float fov;
            if (wearingShoulderRig(player)) {
                view = shoulderLensView(player, wobbleYaw, wobblePitch);
                fov = dev.nano.ndidisplays.item.ShoulderCameraItem.fov(
                        player.getItemBySlot(net.minecraft.world.entity.EquipmentSlot.CHEST));
            } else {
                float yaw = player.getViewYRot(1.0F);
                float pitch = player.getViewXRot(1.0F);
                Vec3 forward = Vec3.directionFromRotation(pitch, yaw);
                view = new NdiCameraBlockEntity.ViewState(
                        player.getEyePosition(1.0F).add(forward.scale(HANDHELD_FORWARD)),
                        yaw + wobbleYaw, pitch + wobblePitch);
                fov = dev.nano.ndidisplays.ClientConfig.HANDHELD_LENS.get().floatValue();
            }
            capturingShoulderRig = wearingShoulderRig(player);
            beginCapturingSource(operatorFeedName(player));
            try {
                renderView(mc, view, fov, handheldFeed.chunks, ALL);
            } finally {
                endCapturingSource();
                capturingShoulderRig = false;
            }
            if (captureTarget != null) {
                keepShoulderFrame(captureTarget);
            }
            if (watched) {
                readAndSend(handheldFeed, operatorFeedName(player),
                        operatorFps(player), false, captureTarget.viewWidth, captureTarget.viewHeight);
            }
        } catch (Throwable t) {
            LOGGER.warn("[ndidisplays] handheld capture failed: {}", t.toString());
            handheldDue = now + 2.0; // back off, then retry
        }
        return true;
    }

    // --- drones --------------------------------------------------------------
    //
    // Same handheld-style feed (no block entity): one capture per frame, ViewState from
    // the gimbal so the NDI picture matches the FPV the pilot is looking through.

    /**
     * The most-overdue live drone, or null when none is due. Selection only — the budget loop in
     * {@link #onRenderTick} decides whether the slot goes to this drone or to a block rig, by
     * whichever has waited longer. Drones used to capture ahead of the loop and consume the whole
     * frame, which starved every rig the moment one 60 fps drone went live: jib and dolly feeds
     * fell to a few frames per second and their motion visibly stepped.
     */
    private static Feed findDueDrone(LocalPlayer player, double now) {
        Feed due = null;
        double bestDue = Double.MAX_VALUE;
        for (Feed feed : DRONE_FEEDS.values()) {
            DroneEntity drone = feed.drone;
            if (drone == null || drone.isRemoved() || !drone.isLive()) {
                feed.closeSender();
                continue;
            }
            if (drone.distanceToSqr(player) > cameraRangeSqr()) {
                continue;
            }
            boolean wanted = frameWanted(feed, drone.getEffectiveSourceName(), drone.getWidth(), drone.getHeight(),
                    drone.getFps(), now);
            if (feed.viewers > 0) {
                watchedFlying++;
                watchedFps += drone.getFps();
            }
            if (wanted && feed.nextDue < bestDue) {
                bestDue = feed.nextDue;
                due = feed;
            }
        }
        return due;
    }

    private static void captureDrone(Minecraft mc, Feed due, double now) {
        DroneEntity drone = due.drone;
        int fps = rateFor(drone.getFps());
        frameTaken(due, 1.0 / fps, now);
        try {
            if (lastShadersActive) {
                capturingDrone = drone;
                try {
                    captureAndSendShaderMode(mc, due, drone.getEffectiveSourceName(),
                            drone.viewState(framePartialTick), drone.getFov(), drone.getFps(), false, now);
                } finally {
                    capturingDrone = null;
                }
                return;
            }
            int width = drone.getWidth();
            int height = drone.getHeight();
            captureTarget = acquireCaptureTarget(width, height);
            capturingDrone = drone;
            startTiming(due);
            beginCapturingSource(drone.getEffectiveSourceName());
            try {
                // The real partial tick, not 1.0F: a fixed value pins the gimbal pose to whole
                // game ticks, so a flying drone's feed steps at 20 Hz however fast it captures —
                // the same judder the block rigs had before framePartialTick existed.
                renderView(mc, drone.viewState(framePartialTick), drone.getFov(), due.chunks, ALL);
            } finally {
                endCapturingSource();
                capturingDrone = null;
            }
            readAndSend(due, drone.getEffectiveSourceName(), fps, false,
                    captureTarget.viewWidth, captureTarget.viewHeight);
        } catch (Throwable t) {
            LOGGER.warn("[ndidisplays] drone capture failed: {}", t.toString());
            due.nextDue = now + 2.0;
        }
    }

    private static Feed findDueActiveCam(LocalPlayer player, double now) {
        Feed due = null;
        double bestDue = Double.MAX_VALUE;
        for (Feed feed : ACTIVE_CAM_FEEDS.values()) {
            ActiveCamControllerBlockEntity cam = feed.activeCam;
            if (cam == null || cam.isRemoved() || !cam.isLive()) {
                feed.closeSender();
                continue;
            }
            var pose = ActiveCamClientState.interpolated(cam.getBlockPos(), framePartialTick);
            if (pose == null) {
                pose = cam.pose();
            }
            double dx = pose.x - player.getX();
            double dy = pose.y - player.getY();
            double dz = pose.z - player.getZ();
            if (dx * dx + dy * dy + dz * dz > cameraRangeSqr()) {
                continue;
            }
            boolean wanted = frameWanted(feed, cam.getEffectiveSourceName(), cam.getWidth(), cam.getHeight(),
                    cam.getFps(), now);
            if (feed.viewers > 0) {
                watchedFlying++;
                watchedFps += cam.getFps();
            }
            if (wanted && feed.nextDue < bestDue) {
                bestDue = feed.nextDue;
                due = feed;
            }
        }
        return due;
    }

    private static void captureActiveCam(Minecraft mc, Feed due, double now) {
        ActiveCamControllerBlockEntity cam = due.activeCam;
        int fps = rateFor(cam.getFps());
        frameTaken(due, 1.0 / fps, now);
        try {
            var pose = ActiveCamClientState.interpolated(cam.getBlockPos(), framePartialTick);
            if (pose == null) {
                pose = cam.pose();
            }
            if (lastShadersActive) {
                capturingActiveCam = cam.getBlockPos();
                try {
                    captureAndSendShaderMode(mc, due, cam.getEffectiveSourceName(),
                            new NdiCameraBlockEntity.ViewState(pose.position(), pose.pan, pose.tilt),
                            pose.fov, cam.getFps(), false, now);
                } finally {
                    capturingActiveCam = null;
                }
                return;
            }
            int width = cam.getWidth();
            int height = cam.getHeight();
            captureTarget = acquireCaptureTarget(width, height);
            capturingActiveCam = cam.getBlockPos();
            startTiming(due);
            beginCapturingSource(cam.getEffectiveSourceName());
            try {
                renderView(mc, new NdiCameraBlockEntity.ViewState(pose.position(), pose.pan, pose.tilt),
                        pose.fov, due.chunks, ALL);
            } finally {
                endCapturingSource();
                capturingActiveCam = null;
            }
            readAndSend(due, cam.getEffectiveSourceName(), fps, false,
                    captureTarget.viewWidth, captureTarget.viewHeight);
        } catch (Throwable t) {
            LOGGER.warn("[ndidisplays] active cam capture failed: {}", t.toString());
            due.nextDue = now + 2.0;
        }
    }

    // --- web terminals -------------------------------------------------------
    //
    // Each terminal renders a page into a Chromium-owned GL texture. To put that on the network
    // the texture is blitted into a capture target and handed to the same readAndSend path the
    // camera rigs use: PBO readback, honest frame-rate advertising, sender lifecycle. Reusing it
    // rather than writing a second sender means browsers inherit every fix that path has had.

    private static final Map<BlockPos, Feed> WEB_FEEDS = new java.util.HashMap<>();

    /** One line the first time a page actually reaches the network. */
    private static boolean loggedWebPublish;

    private static final Map<BlockPos, dev.nano.ndidisplays.block.WebTerminalBlockEntity>
            WEB_TERMINALS = new java.util.concurrent.ConcurrentHashMap<>();

    /** Registers a terminal for publishing; its renderer calls this while it is in view. */
    public static void noteWebTerminal(dev.nano.ndidisplays.block.WebTerminalBlockEntity be) {
        WEB_TERMINALS.put(be.getBlockPos().immutable(), be);
    }

    // --- computers: same publishing contract as web terminals, pixels from the native OS ---

    private static final Map<BlockPos, dev.nano.ndidisplays.block.ComputerBlockEntity>
            COMPUTERS = new java.util.concurrent.ConcurrentHashMap<>();
    private static final Map<BlockPos, Feed> COMPUTER_FEEDS = new java.util.HashMap<>();

    public static void noteComputer(dev.nano.ndidisplays.block.ComputerBlockEntity be) {
        COMPUTERS.put(be.getBlockPos().immutable(), be);
    }

    // --- vision switchers: the program output, transitions composited on the GPU ---

    private static final Map<BlockPos, dev.nano.ndidisplays.block.SwitcherBlockEntity>
            SWITCHERS = new java.util.concurrent.ConcurrentHashMap<>();
    private static final Map<BlockPos, Feed> SWITCHER_FEEDS = new java.util.HashMap<>();

    public static void noteSwitcher(dev.nano.ndidisplays.block.SwitcherBlockEntity be) {
        SWITCHERS.put(be.getBlockPos().immutable(), be);
    }

    private static void tickSwitchers(double now) {
        if (SWITCHERS.isEmpty()) {
            return;
        }
        java.util.Iterator<Map.Entry<BlockPos,
                dev.nano.ndidisplays.block.SwitcherBlockEntity>> it =
                SWITCHERS.entrySet().iterator();
        while (it.hasNext()) {
            Map.Entry<BlockPos, dev.nano.ndidisplays.block.SwitcherBlockEntity> e = it.next();
            dev.nano.ndidisplays.block.SwitcherBlockEntity be = e.getValue();
            if (be.isRemoved()) {
                Feed dead = SWITCHER_FEEDS.remove(e.getKey());
                if (dead != null) {
                    dead.release();
                }
                it.remove();
                continue;
            }
            if (!be.isBroadcasting()) {
                Feed off = SWITCHER_FEEDS.remove(e.getKey());
                if (off != null) {
                    off.release();
                }
                continue;
            }
            Feed feed = SWITCHER_FEEDS.computeIfAbsent(e.getKey(), k -> new Feed(null));
            if (!frameWanted(feed, be.getEffectiveSourceName(), be.getWidth(), be.getHeight(), be.getFps(), now)) {
                continue;
            }
            frameTaken(feed, 1.0 / Math.max(1, be.getFps()), now);
            try {
                publishSwitcherFrame(feed, be);
            } catch (Throwable t) {
                LOGGER.warn("[ndidisplays] switcher {} publish failed: {}",
                        be.getEffectiveSourceName(), t.toString());
                feed.nextDue = now + 2.0;
            }
        }
    }

    private static int switcherTex(String source) {
        if (source == null || source.isBlank()) {
            return 0;
        }
        dev.nano.ndidisplays.client.ndi.NdiStream stream =
                dev.nano.ndidisplays.client.ndi.NdiManager.acquire(source);
        if (stream == null) {
            return 0;
        }
        stream.uploadIfNeeded();
        return stream.getTextureId();
    }

    /**
     * The program frame, transitions included: draw the outgoing input, then blend the incoming
     * one on top per the selected style — mix crossfades, dip passes through black, wipe slides
     * a hard edge across. Black is a first-class input (texture 0 draws nothing over the clear).
     */
    private static void publishSwitcherFrame(Feed feed,
            dev.nano.ndidisplays.block.SwitcherBlockEntity be) {
        captureTarget = acquireCaptureTarget(be.getWidth(), be.getHeight());

        Minecraft mc = Minecraft.getInstance();
        long gameTime = mc.level == null ? 0L : mc.level.getGameTime();
        float p = be.transitionProgress(gameTime, framePartialTick);
        boolean inTrans = be.transitioning(gameTime) && p < 1.0F;
        int toTex = switcherTex(be.busSource(be.getProgram()));
        int fromTex = inTrans ? switcherTex(be.busSource(be.getTransFrom())) : 0;

        Matrix4f oldProjection = new Matrix4f(RenderSystem.getProjectionMatrix());
        com.mojang.blaze3d.vertex.VertexSorting oldSorting = RenderSystem.getVertexSorting();
        com.mojang.blaze3d.vertex.PoseStack modelView = RenderSystem.getModelViewStack();

        captureTarget.setClearColor(0.0F, 0.0F, 0.0F, 1.0F);
        captureTarget.clear(Minecraft.ON_OSX);
        captureTarget.bindWrite(true);
        RenderSystem.setProjectionMatrix(new Matrix4f(),
                com.mojang.blaze3d.vertex.VertexSorting.ORTHOGRAPHIC_Z);
        modelView.pushPose();
        modelView.setIdentity();
        RenderSystem.applyModelViewMatrix();
        RenderSystem.disableDepthTest();
        RenderSystem.disableCull();
        try {
            if (!inTrans) {
                RenderSystem.disableBlend();
                switcherQuad(toTex, -1.0F, 1.0F, 0.0F, 1.0F, 1.0F);
            } else {
                int style = be.getStyle();
                RenderSystem.disableBlend();
                if (style == dev.nano.ndidisplays.block.SwitcherBlockEntity.STYLE_WIPE) {
                    switcherQuad(fromTex, -1.0F, 1.0F, 0.0F, 1.0F, 1.0F);
                    // the incoming picture slides in from the left with a hard edge
                    switcherQuad(toTex, -1.0F, -1.0F + 2.0F * p, 0.0F, p, 1.0F);
                } else if (style == dev.nano.ndidisplays.block.SwitcherBlockEntity.STYLE_DIP) {
                    boolean firstHalf = p < 0.5F;
                    switcherQuad(firstHalf ? fromTex : toTex, -1.0F, 1.0F, 0.0F, 1.0F, 1.0F);
                    RenderSystem.enableBlend();
                    RenderSystem.defaultBlendFunc();
                    float black = firstHalf ? p * 2.0F : 2.0F - p * 2.0F;
                    switcherBlack(black);
                } else { // MIX
                    switcherQuad(fromTex, -1.0F, 1.0F, 0.0F, 1.0F, 1.0F);
                    RenderSystem.enableBlend();
                    RenderSystem.defaultBlendFunc();
                    switcherQuad(toTex, -1.0F, 1.0F, 0.0F, 1.0F, p);
                }
            }
        } finally {
            RenderSystem.disableBlend();
            RenderSystem.setProjectionMatrix(oldProjection, oldSorting);
            modelView.popPose();
            RenderSystem.applyModelViewMatrix();
            RenderSystem.enableCull();
            RenderSystem.enableDepthTest();
            captureTarget.unbindWrite();
            Minecraft.getInstance().getMainRenderTarget().bindWrite(true);
        }

        readAndSend(feed, be.getEffectiveSourceName(), be.getFps(), false,
                captureTarget.viewWidth, captureTarget.viewHeight);
    }

    /** Full-height textured quad from clip x0..x1, sampling u 0..uMax, at the given alpha. */
    private static void switcherQuad(int tex, float x0, float x1, float u0, float u1, float alpha) {
        if (tex == 0) {
            return; // black input: the cleared target already is black
        }
        RenderSystem.setShader(net.minecraft.client.renderer.GameRenderer::getPositionTexColorShader);
        RenderSystem.setShaderTexture(0, tex);
        BufferBuilder b = Tesselator.getInstance().getBuilder();
        b.begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_TEX_COLOR);
        int a = (int) (alpha * 255.0F);
        b.vertex(x0, -1.0F, 0.0F).uv(u0, 1.0F).color(255, 255, 255, a).endVertex();
        b.vertex(x1, -1.0F, 0.0F).uv(u1, 1.0F).color(255, 255, 255, a).endVertex();
        b.vertex(x1, 1.0F, 0.0F).uv(u1, 0.0F).color(255, 255, 255, a).endVertex();
        b.vertex(x0, 1.0F, 0.0F).uv(u0, 0.0F).color(255, 255, 255, a).endVertex();
        BufferUploader.drawWithShader(b.end());
    }

    private static void switcherBlack(float alpha) {
        RenderSystem.setShader(net.minecraft.client.renderer.GameRenderer::getPositionColorShader);
        BufferBuilder b = Tesselator.getInstance().getBuilder();
        b.begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_COLOR);
        int a = (int) (Math.min(1.0F, alpha) * 255.0F);
        b.vertex(-1.0F, -1.0F, 0.0F).color(0, 0, 0, a).endVertex();
        b.vertex(1.0F, -1.0F, 0.0F).color(0, 0, 0, a).endVertex();
        b.vertex(1.0F, 1.0F, 0.0F).color(0, 0, 0, a).endVertex();
        b.vertex(-1.0F, 1.0F, 0.0F).color(0, 0, 0, a).endVertex();
        BufferUploader.drawWithShader(b.end());
    }

    /** True while something on the network receives this computer's screen. */
    public static boolean computerWatched(BlockPos pos) {
        Feed feed = COMPUTER_FEEDS.get(pos);
        return feed != null && hasViewers(feed, GLFW.glfwGetTime());
    }

    private static void tickComputers(double now) {
        if (COMPUTERS.isEmpty()) {
            return;
        }
        java.util.Iterator<Map.Entry<BlockPos,
                dev.nano.ndidisplays.block.ComputerBlockEntity>> it =
                COMPUTERS.entrySet().iterator();
        while (it.hasNext()) {
            Map.Entry<BlockPos, dev.nano.ndidisplays.block.ComputerBlockEntity> e = it.next();
            dev.nano.ndidisplays.block.ComputerBlockEntity be = e.getValue();
            if (be.isRemoved()) {
                Feed dead = COMPUTER_FEEDS.remove(e.getKey());
                if (dead != null) {
                    dead.release();
                }
                it.remove();
                continue;
            }
            if (!be.isBroadcasting()) {
                Feed off = COMPUTER_FEEDS.remove(e.getKey());
                if (off != null) {
                    off.release();
                }
                continue;
            }
            int tex = dev.nano.ndidisplays.client.computer.Computers.textureId(be.getBlockPos());
            if (tex == 0) {
                continue;   // the OS has not painted yet, nothing worth announcing
            }
            Feed feed = COMPUTER_FEEDS.computeIfAbsent(e.getKey(), k -> new Feed(null));
            if (!frameWanted(feed, be.getEffectiveSourceName(), be.getWidth(), be.getHeight(), be.getFps(), now)) {
                continue;
            }
            frameTaken(feed, 1.0 / Math.max(1, be.getFps()), now);
            try {
                publishComputerFrame(feed, be, tex);
            } catch (Throwable t) {
                LOGGER.warn("[ndidisplays] computer {} publish failed: {}",
                        be.getEffectiveSourceName(), t.toString());
                feed.nextDue = now + 2.0;
            }
        }
    }

    /**
     * Blits the machine's desktop framebuffer into a capture target and ships it. Identical
     * discipline to {@link #publishWebFrame}, with one difference: a render target's texture is
     * already bottom-up (unlike CEF's top-down image), so the copy keeps V upright and the
     * flip in readAndSend lands the published frame the right way round.
     */
    private static void publishComputerFrame(Feed feed,
            dev.nano.ndidisplays.block.ComputerBlockEntity be, int tex) {
        captureTarget = acquireCaptureTarget(be.getWidth(), be.getHeight());

        Matrix4f oldProjection = new Matrix4f(RenderSystem.getProjectionMatrix());
        com.mojang.blaze3d.vertex.VertexSorting oldSorting = RenderSystem.getVertexSorting();
        com.mojang.blaze3d.vertex.PoseStack modelView = RenderSystem.getModelViewStack();

        captureTarget.bindWrite(true);
        RenderSystem.setProjectionMatrix(new Matrix4f(),
                com.mojang.blaze3d.vertex.VertexSorting.ORTHOGRAPHIC_Z);
        modelView.pushPose();
        modelView.setIdentity();
        RenderSystem.applyModelViewMatrix();
        RenderSystem.disableDepthTest();
        RenderSystem.disableBlend();
        RenderSystem.disableCull();
        try {
            RenderSystem.setShader(net.minecraft.client.renderer.GameRenderer::getPositionTexShader);
            RenderSystem.setShaderTexture(0, tex);
            BufferBuilder b = Tesselator.getInstance().getBuilder();
            b.begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_TEX);
            b.vertex(-1.0F, -1.0F, 0.0F).uv(0.0F, 0.0F).endVertex();
            b.vertex(1.0F, -1.0F, 0.0F).uv(1.0F, 0.0F).endVertex();
            b.vertex(1.0F, 1.0F, 0.0F).uv(1.0F, 1.0F).endVertex();
            b.vertex(-1.0F, 1.0F, 0.0F).uv(0.0F, 1.0F).endVertex();
            BufferUploader.drawWithShader(b.end());
        } finally {
            RenderSystem.setProjectionMatrix(oldProjection, oldSorting);
            modelView.popPose();
            RenderSystem.applyModelViewMatrix();
            RenderSystem.enableCull();
            RenderSystem.enableDepthTest();
            captureTarget.unbindWrite();
            Minecraft.getInstance().getMainRenderTarget().bindWrite(true);
        }

        readAndSend(feed, be.getEffectiveSourceName(), be.getFps(), false,
                captureTarget.viewWidth, captureTarget.viewHeight);
    }

    /** Names of terminals currently on air, so they can be picked as sources in the GUIs. */
    public static java.util.List<String> getWebTerminalNames() {
        java.util.List<String> names = new java.util.ArrayList<>();
        for (dev.nano.ndidisplays.block.WebTerminalBlockEntity be : WEB_TERMINALS.values()) {
            if (!be.isRemoved() && be.isBroadcasting()) {
                names.add(be.getEffectiveSourceName());
            }
        }
        names.sort(String::compareToIgnoreCase);
        return names;
    }

    private static void tickWebTerminals(double now) {
        if (WEB_TERMINALS.isEmpty()) {
            return;
        }
        java.util.Iterator<Map.Entry<BlockPos,
                dev.nano.ndidisplays.block.WebTerminalBlockEntity>> it =
                WEB_TERMINALS.entrySet().iterator();
        while (it.hasNext()) {
            Map.Entry<BlockPos, dev.nano.ndidisplays.block.WebTerminalBlockEntity> e = it.next();
            dev.nano.ndidisplays.block.WebTerminalBlockEntity be = e.getValue();
            if (be.isRemoved()) {
                Feed dead = WEB_FEEDS.remove(e.getKey());
                if (dead != null) {
                    dead.release();
                }
                it.remove();
                continue;
            }
            if (!be.isBroadcasting()) {
                Feed off = WEB_FEEDS.remove(e.getKey());
                if (off != null) {
                    off.release();
                }
                continue;
            }
            dev.nano.ndidisplays.client.web.WebBrowsers.Session session =
                    dev.nano.ndidisplays.client.web.WebBrowsers.peek(be.getBlockPos());
            if (session == null || session.textureId() == 0) {
                continue;   // nothing rendered yet, so nothing worth announcing
            }
            Feed feed = WEB_FEEDS.computeIfAbsent(e.getKey(), k -> new Feed(null));
            if (!frameWanted(feed, be.getEffectiveSourceName(), session.width(), session.height(), be.getFps(), now)) {
                continue;
            }
            frameTaken(feed, 1.0 / Math.max(1, be.getFps()), now);
            try {
                publishWebFrame(feed, be, session);
            } catch (Throwable t) {
                LOGGER.warn("[ndidisplays] web terminal {} publish failed: {}",
                        be.getEffectiveSourceName(), t.toString());
                feed.nextDue = now + 2.0;
            }
        }
    }

    private static void publishWebFrame(Feed feed,
            dev.nano.ndidisplays.block.WebTerminalBlockEntity be,
            dev.nano.ndidisplays.client.web.WebBrowsers.Session session) {
        int width = session.width();
        int height = session.height();
        captureTarget = acquireCaptureTarget(width, height);

        // Blit the page into the capture target.
        //
        // Both matrices have to be set, and set to identity, because this runs on a render *tick*
        // after the frame: whatever the GUI or world pass left behind is still current, and
        // getPositionTexShader multiplies by it. An earlier version drew a clip-space quad while
        // assuming identity, so under the leftover matrices it landed somewhere tiny and left the
        // target cleared — a perfectly discoverable NDI source carrying solid black.
        //
        // Same identity-matrix, NDC-quad approach LedWallBaker already uses for its off-screen
        // bake. The old projection is copied, not aliased, since the returned matrix is mutable.
        //
        // readAndSend reads the target bottom-up and flips it, and CEF's image is top-down, so V
        // is sampled inverted (1 at the quad's bottom) to keep the published frame upright.
        Matrix4f oldProjection = new Matrix4f(RenderSystem.getProjectionMatrix());
        com.mojang.blaze3d.vertex.VertexSorting oldSorting = RenderSystem.getVertexSorting();
        com.mojang.blaze3d.vertex.PoseStack modelView = RenderSystem.getModelViewStack();

        captureTarget.bindWrite(true);
        RenderSystem.setProjectionMatrix(new Matrix4f(),
                com.mojang.blaze3d.vertex.VertexSorting.ORTHOGRAPHIC_Z);
        modelView.pushPose();
        modelView.setIdentity();
        RenderSystem.applyModelViewMatrix();
        RenderSystem.disableDepthTest();
        RenderSystem.disableBlend();
        RenderSystem.disableCull();
        try {
            RenderSystem.setShader(net.minecraft.client.renderer.GameRenderer::getPositionTexShader);
            RenderSystem.setShaderTexture(0, session.textureId());
            BufferBuilder b = Tesselator.getInstance().getBuilder();
            b.begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_TEX);
            b.vertex(-1.0F, -1.0F, 0.0F).uv(0.0F, 1.0F).endVertex();
            b.vertex(1.0F, -1.0F, 0.0F).uv(1.0F, 1.0F).endVertex();
            b.vertex(1.0F, 1.0F, 0.0F).uv(1.0F, 0.0F).endVertex();
            b.vertex(-1.0F, 1.0F, 0.0F).uv(0.0F, 0.0F).endVertex();
            BufferUploader.drawWithShader(b.end());
        } finally {
            RenderSystem.setProjectionMatrix(oldProjection, oldSorting);
            modelView.popPose();
            RenderSystem.applyModelViewMatrix();
            RenderSystem.enableCull();
            RenderSystem.enableDepthTest();
            captureTarget.unbindWrite();
            Minecraft.getInstance().getMainRenderTarget().bindWrite(true);
        }

        if (!loggedWebPublish) {
            loggedWebPublish = true;
            LOGGER.info("[ndidisplays] publishing '{}' at {}x{}", be.getEffectiveSourceName(),
                    captureTarget.viewWidth, captureTarget.viewHeight);
        }

        readAndSend(feed, be.getEffectiveSourceName(), be.getFps(), false,
                captureTarget.viewWidth, captureTarget.viewHeight);
    }

    // --- shoulder rig optics -------------------------------------------------

    // Where the lens actually is on the body. These offsets are what make the feed read as a
    // camera on the operator's shoulder rather than a copy of their eye view: it sits lower than
    // the eyes and clearly off to one side, so the parallax is visible.
    //
    // A player's eyes are at 1.62; the shoulder plate is a good 0.25 below that. The forward
    // offset stays small on purpose — an earlier version pushed it 0.78 along the aim to keep the
    // rig out of its own shot, which put the lens at the eye plane and made the feed
    // indistinguishable from first person. Hiding the wearer during capture solves that properly,
    // so the lens can sit where the hardware really is.

    /** Lens height above the operator's feet, blocks — shoulder level, below the eyes. */
    private static final double LENS_UP = 1.37;
    /** Lens offset to the operator's right, where the rig is mounted. */
    private static final double LENS_RIGHT = 0.44;
    /** Small forward offset, clearing the operator's own chest. */
    private static final double LENS_FORWARD = 0.24;

    /**
     * Where the shoulder rig's lens is and where it points.
     *
     * The operator aims it by looking: yaw and pitch come from the head, with the rig's own
     * pan and tilt as trim on top, so a fixed offset can be dialled in and then the shot framed
     * by turning. Aiming it off the body instead was more physically honest but made the camera
     * feel unaimable, which is not a trade worth making.
     *
     * The mount stays on the body, so the rig still sits on the shoulder as the operator turns;
     * only the aim tracks the head.
     */
    private static NdiCameraBlockEntity.ViewState shoulderLensView(LocalPlayer player,
                                                                   float wobbleYaw,
                                                                   float wobblePitch) {
        net.minecraft.world.item.ItemStack rig =
                player.getItemBySlot(net.minecraft.world.entity.EquipmentSlot.CHEST);
        float yaw = player.getViewYRot(framePartialTick)
                + dev.nano.ndidisplays.item.ShoulderCameraItem.pan(rig) + wobbleYaw;
        float pitch = player.getViewXRot(framePartialTick)
                + dev.nano.ndidisplays.item.ShoulderCameraItem.tilt(rig) + wobblePitch;

        // Mount point rides the body; right and forward come from the body yaw so the rig stays
        // bolted to the shoulder rather than sliding around as the head turns.
        float bodyYaw = net.minecraft.util.Mth.rotLerp(
                framePartialTick, player.yBodyRotO, player.yBodyRot);
        double bodyRad = Math.toRadians(bodyYaw);
        Vec3 forwardBody = new Vec3(-Math.sin(bodyRad), 0.0, Math.cos(bodyRad));
        Vec3 rightBody = new Vec3(-forwardBody.z, 0.0, forwardBody.x);
        Vec3 mount = player.getPosition(framePartialTick)
                .add(0.0, LENS_UP, 0.0)
                .add(rightBody.scale(LENS_RIGHT))
                .add(forwardBody.scale(0.12));
        Vec3 aim = Vec3.directionFromRotation(pitch, yaw);
        return new NdiCameraBlockEntity.ViewState(mount.add(aim.scale(LENS_FORWARD)), yaw, pitch);
    }

    /**
     * True while the shoulder rig's own feed is being captured.
     *
     * The lens sits on the operator's shoulder, so the operator — and the rig bolted to them —
     * are directly in front of it and fill the frame. Pushing the lens further forward only
     * trades one clipping artefact for another, so the wearer is hidden for the duration of
     * their own capture instead, which is also what a real shoulder camera "sees".
     */
    public static boolean isCapturingShoulderRig() {
        return capturingShoulderRig;
    }

    private static boolean capturingShoulderRig;
    private static DroneEntity capturingDrone;
    private static BlockPos capturingActiveCam;

    public static boolean isCapturingDrone(DroneEntity drone) {
        return capturingDrone != null && capturingDrone == drone;
    }

    public static boolean isCapturingActiveCam(BlockPos controller) {
        return capturingActiveCam != null && capturingActiveCam.equals(controller);
    }

    public static boolean isHidingDroneRider(net.minecraft.world.entity.player.Player player) {
        return capturingDrone != null && player.getVehicle() == capturingDrone;
    }

    /**
     * Colour texture of the most recent shoulder-rig capture, or 0 when there is none.
     *
     * Operator mode draws this to the screen, which is what makes it genuinely "through the
     * lens": the picture shown is the exact frame that went out on NDI, not an approximation of
     * the camera's angle. It costs nothing extra — the frame has already been rendered for the
     * feed, so this is a blit of a texture that exists either way.
     */
    public static int shoulderCaptureTexture() {
        return shoulderCaptureTex;
    }

    public static int shoulderCaptureWidth() {
        return shoulderCaptureW;
    }

    public static int shoulderCaptureHeight() {
        return shoulderCaptureH;
    }

    private static int shoulderCaptureTex;
    private static int shoulderCaptureW;
    private static int shoulderCaptureH;
    private static RenderTarget shoulderMonitor;

    /**
     * Copies the rig's frame into its own target. Capture targets are pooled by size, so the one
     * the rig just rendered into is redrawn by the next capture of the same size; a monitor
     * sampling it directly would show whichever feed went last.
     */
    private static void keepShoulderFrame(RenderTarget src) {
        int w = src.viewWidth;
        int h = src.viewHeight;
        if (shoulderMonitor == null || shoulderMonitor.viewWidth != w
                || shoulderMonitor.viewHeight != h) {
            if (shoulderMonitor != null) {
                shoulderMonitor.destroyBuffers();
            }
            shoulderMonitor = new com.mojang.blaze3d.pipeline.TextureTarget(
                    w, h, false, Minecraft.ON_OSX);
        }
        com.mojang.blaze3d.platform.GlStateManager._glBindFramebuffer(
                org.lwjgl.opengl.GL30.GL_READ_FRAMEBUFFER, src.frameBufferId);
        com.mojang.blaze3d.platform.GlStateManager._glBindFramebuffer(
                org.lwjgl.opengl.GL30.GL_DRAW_FRAMEBUFFER, shoulderMonitor.frameBufferId);
        org.lwjgl.opengl.GL30.glBlitFramebuffer(0, 0, w, h, 0, 0, w, h,
                org.lwjgl.opengl.GL11.GL_COLOR_BUFFER_BIT, org.lwjgl.opengl.GL11.GL_NEAREST);
        // Make the copy opaque. The sky pass leaves a strip around the horizon, between the sky
        // dome and the below-horizon plane, that only the clear colour fills — fog-coloured with
        // alpha 0 — and the textured shaders discard alpha-0 pixels, which showed the monitor's
        // bare panel through the picture as a black bar along the horizon.
        com.mojang.blaze3d.platform.GlStateManager._glBindFramebuffer(
                org.lwjgl.opengl.GL30.GL_FRAMEBUFFER, shoulderMonitor.frameBufferId);
        com.mojang.blaze3d.platform.GlStateManager._colorMask(false, false, false, true);
        com.mojang.blaze3d.platform.GlStateManager._clearColor(0.0F, 0.0F, 0.0F, 1.0F);
        com.mojang.blaze3d.platform.GlStateManager._clear(
                org.lwjgl.opengl.GL11.GL_COLOR_BUFFER_BIT, Minecraft.ON_OSX);
        com.mojang.blaze3d.platform.GlStateManager._colorMask(true, true, true, true);
        // Back to the screen, not to the capture. This runs after renderView has already restored
        // main, so leaving the capture bound here sent the player's whole next frame (sky pass
        // onwards) into the camera's buffer: no sky clear on screen, old frames smearing into
        // streaks, and world pixels painted over the pause menu. readAndSend binds its own read
        // framebuffer, so nothing after this needs the capture bound.
        Minecraft.getInstance().getMainRenderTarget().bindWrite(true);
        shoulderCaptureTex = shoulderMonitor.getColorTextureId();
        shoulderCaptureW = w;
        shoulderCaptureH = h;
    }

    private static void dropShoulderFrame() {
        if (shoulderMonitor != null) {
            shoulderMonitor.destroyBuffers();
            shoulderMonitor = null;
        }
        shoulderCaptureTex = 0;
    }

    // --- NDI PTZ control ---------------------------------------------------
    //
    // A PTZ rig's sender advertises the NDI PTZ capability, so receivers (NDI Studio
    // Monitor, hardware controllers, vMix, ...) show pan/tilt/zoom controls for it.
    // Their commands come back over the connection as XML metadata, polled here and
    // applied to the rig — locally for instant response, and via the normal config
    // packet (rate-limited) so the change is server-authoritative and synced.

    /** FOV degrees per second at full zoom-speed deflection. */
    private static final float PTZ_ZOOM_FOV_PER_SEC = 50.0F;

    /** Widest and tightest FOV reachable from a PTZ controller's zoom axis. */
    private static final float PTZ_FOV_WIDE = 110.0F;
    private static final float PTZ_FOV_TELE = 10.0F;

    private static void advertisePtz(DevolaySender sender) {
        try (DevolayMetadataFrame caps = new DevolayMetadataFrame()) {
            caps.setData("<ndi_capabilities ntk_ptz=\"true\"/>");
            sender.addConnectionMetadata(caps);
        } catch (Throwable t) {
            LOGGER.warn("[ndidisplays] could not advertise PTZ capability: {}", t.toString());
        }
    }

    /** Drains pending PTZ commands from this rig's connected receivers and applies them. */
    private static void pollPtzControl(Feed feed, double now) {
        NdiCameraBlockEntity be = feed.be;
        if (feed.sender == null || be.getKind() != CameraKind.PTZ) {
            return;
        }
        if (feed.ptzMeta == null) {
            feed.ptzMeta = new DevolayMetadataFrame();
        }
        for (int i = 0; i < 16; i++) {
            DevolayFrameType type;
            try {
                type = feed.sender.sendCapture(feed.ptzMeta, 0);
            } catch (IllegalArgumentException unknownType) {
                continue; // NDI 6 frame type unknown to Devolay's enum; skip it
            } catch (Throwable t) {
                return;
            }
            if (type != DevolayFrameType.METADATA) {
                break;
            }
            String xml = feed.ptzMeta.getData();
            if (xml != null) {
                handlePtzCommand(feed, xml);
            }
        }

        // Continuous motion: integrate the controller's velocity axes. The configured
        // slew rate is the max pan/tilt speed, matching how the head eases visually.
        double dt = Math.min(now - feed.ptzLastIntegrate, 0.25);
        feed.ptzLastIntegrate = now;
        if (dt > 0 && (feed.ptzPanSpeed != 0 || feed.ptzTiltSpeed != 0 || feed.ptzZoomSpeed != 0)) {
            applyPtz(feed,
                    be.getPan() + feed.ptzPanSpeed * be.getPtzSpeed() * (float) dt,
                    be.getTilt() + feed.ptzTiltSpeed * be.getPtzSpeed() * (float) dt,
                    be.getFov() - feed.ptzZoomSpeed * PTZ_ZOOM_FOV_PER_SEC * (float) dt);
        }

        // Server sync, rate-limited: the local applyConfig above gives instant response;
        // this persists it and relays to other players.
        if (feed.ptzDirty && now - feed.ptzLastSent > 0.1) {
            feed.ptzLastSent = now;
            feed.ptzDirty = false;
            NetworkHandler.CHANNEL.sendToServer(new UpdateCameraConfigPacket(
                    be.getBlockPos(), be.getSourceName(), be.isActive(), be.getResolutionIndex(),
                    be.getFps(), be.getFov(), be.getPan(), be.getTilt(),
                    be.getPtzSpeed(), 0.0F, 0.0F));
        }
    }

    private static void handlePtzCommand(Feed feed, String xml) {
        NdiCameraBlockEntity be = feed.be;
        // Order matters: "pan_tilt_speed" contains "pan_tilt", "zoom_speed" contains "zoom".
        if (xml.contains("<ntk_ptz_pan_tilt_speed")) {
            feed.ptzPanSpeed = ptzAttr(xml, "pan_speed", 0.0F);
            feed.ptzTiltSpeed = ptzAttr(xml, "tilt_speed", 0.0F);
        } else if (xml.contains("<ntk_ptz_pan_tilt")) {
            feed.ptzPanSpeed = 0.0F;
            feed.ptzTiltSpeed = 0.0F;
            applyPtz(feed, ptzAttr(xml, "pan", 0.0F) * 180.0F,
                    ptzAttr(xml, "tilt", 0.0F) * 85.0F, be.getFov());
        } else if (xml.contains("<ntk_ptz_zoom_speed")) {
            feed.ptzZoomSpeed = ptzAttr(xml, "zoom_speed", 0.0F);
        } else if (xml.contains("<ntk_ptz_zoom")) {
            feed.ptzZoomSpeed = 0.0F;
            float zoom = ptzAttr(xml, "zoom", 0.5F);
            applyPtz(feed, be.getPan(), be.getTilt(),
                    PTZ_FOV_WIDE - zoom * (PTZ_FOV_WIDE - PTZ_FOV_TELE));
        } else if (xml.contains("<ntk_ptz_store_preset")) {
            int idx = (int) ptzAttr(xml, "index", -1.0F);
            if (idx >= 0 && idx < feed.ptzPresets.length) {
                feed.ptzPresets[idx] = new float[]{be.getPan(), be.getTilt(), be.getFov()};
            }
        } else if (xml.contains("<ntk_ptz_recall_preset")) {
            int idx = (int) ptzAttr(xml, "index", -1.0F);
            if (idx >= 0 && idx < feed.ptzPresets.length && feed.ptzPresets[idx] != null) {
                float[] p = feed.ptzPresets[idx];
                feed.ptzPanSpeed = 0.0F;
                feed.ptzTiltSpeed = 0.0F;
                feed.ptzZoomSpeed = 0.0F;
                applyPtz(feed, p[0], p[1], p[2]);
            }
        }
        // Focus / exposure / white-balance commands have no analogue here and are ignored.
    }

    /** Applies new pan/tilt/fov locally (instant easing target) and marks for server sync. */
    private static void applyPtz(Feed feed, float pan, float tilt, float fov) {
        NdiCameraBlockEntity be = feed.be;
        be.applyConfig(be.getSourceName(), be.isActive(), be.getResolutionIndex(), be.getFps(),
                fov, pan, tilt, be.getPtzSpeed(), 0.0F, 0.0F);
        feed.ptzDirty = true;
    }

    /** Pulls a float attribute out of an NDI PTZ metadata tag; no XML library needed. */
    private static float ptzAttr(String xml, String name, float fallback) {
        int at = xml.indexOf(name + "=");
        if (at < 0) {
            return fallback;
        }
        int q1 = xml.indexOf('"', at);
        int q2 = q1 < 0 ? -1 : xml.indexOf('"', q1 + 1);
        if (q2 < 0) {
            return fallback;
        }
        try {
            float value = Float.parseFloat(xml.substring(q1 + 1, q2));
            return Float.isFinite(value) ? value : fallback;
        } catch (NumberFormatException e) {
            return fallback;
        }
    }

    /**
     * Brings the feed's NDI sender online, independently of capturing. A rig must be
     * discoverable (and answer connection queries) before anyone can subscribe to it,
     * and we only want to spend a world render on rigs that someone is actually watching
     * — so the sender exists first and captures follow demand.
     */
    private static void ensureSender(Feed feed, String wantedName, boolean ptz, int width, int height, int fps) {
        if (feed.sender != null && java.util.Objects.equals(wantedName, feed.wantedName)) {
            return;
        }
        feed.wantedName = wantedName;
        String name = dev.nano.ndidisplays.client.ndi.NdiNames.publishable(wantedName, "MC Camera");
        if (feed.sender != null && name.equals(feed.senderName)) {
            return;
        }
        feed.closeSender();
        // Unclocked: the default clocked sender BLOCKS each send to pace frames to the
        // declared rate, stalling the render thread and delivering bursty, late frames
        // that NDI receivers grade as unreliable. We pace captures ourselves.
        feed.sender = new DevolaySender(name, null, false, false);
        feed.senderName = name;
        feed.viewers = 0;
        feed.viewersCheckedAt = 0.0;
        if (ptz) {
            // Tells NDI receivers this source is a controllable PTZ head, so tools like
            // Studio Monitor show their pan/tilt/zoom controls for it.
            advertisePtz(feed.sender);
        }
        LOGGER.info("[ndidisplays] NDI sender '{}' online ({}x{}@{})", name, width, height, fps);
    }

    /**
     * True when at least one NDI receiver is subscribed to this rig — an in-game LED wall,
     * Studio Monitor, OBS, anything. Rigs nobody is watching are never rendered, which is
     * what makes a stage full of placed rigs affordable. Polled, not per-frame.
     */
    private static boolean hasViewers(Feed feed, double now) {
        if (feed.sender == null) {
            return false;
        }
        if (now - feed.viewersCheckedAt > 0.5) {
            feed.viewersCheckedAt = now;
            try {
                feed.viewers = feed.sender.getConnectionCount(0);
            } catch (Throwable t) {
                feed.viewers = 1; // can't tell: assume watched rather than go dark
            }
        }
        return feed.viewers > 0;
    }

    /**
     * Keeps a source on the network and says whether a frame is owed to anyone. Nothing watching
     * means nothing to draw; the first frame follows as soon as something does.
     */
    private static boolean frameWanted(Feed feed, String name, int width, int height, int fps, double now) {
        ensureSender(feed, name, false, width, height, fps);
        if (!hasViewers(feed, now)) {
            feed.nextDue = now;
            feed.dropQueued();
            return false;
        }
        return now >= feed.nextDue && feed.hasRoom();
    }

    /** Owes the next frame one period on, without a burst to catch up after falling behind. */
    private static void frameTaken(Feed feed, double period, double now) {
        feed.nextDue += period;
        if (feed.nextDue < now - period) {
            feed.nextDue = now + period;
        }
    }

    /** Sends one all-black frame on this feed's existing sender ("camera off air"). */
    private static void sendBlackFrame(Feed feed) {
        try {
            feed.awaitSend();
            feed.dropQueued();
            int width = feed.be.getWidth();
            int height = feed.be.getHeight();
            int size = width * height * 4;
            ByteBuffer buf = feed.stagingBuffer(size);
            if (feed.sender == null) {
                return; // stagingBuffer closes the sender when it has to grow
            }
            buf.clear();
            buf.limit(size);
            MemoryUtil.memSet(buf, 0);
            try (DevolayVideoFrame frame = new DevolayVideoFrame()) {
                frame.setResolution(width, height);
                frame.setFourCCType(DevolayFrameFourCCType.BGRX);
                frame.setLineStride(width * 4);
                frame.setFrameRate(feed.be.getFps(), 1);
                frame.setData(buf);
                feed.sender.sendVideoFrameAsync(frame);
            }
        } catch (Throwable t) {
            LOGGER.warn("[ndidisplays] could not send pause frame: {}", t.toString());
        }
    }

    /**
     * Shader-mode capture: the rig view renders through the shader pack's complete
     * pipeline into the real, window-sized main target — no target swap, no window-size
     * spoofing, no vanilla-renderer field surgery, all of which fight the pack (Iris
     * sizes its G-buffers from the window, so spoofing it forced a full pipeline resize
     * every capture — the old black-screen bug). Runs before the player's frame, which
     * then overwrites the main target, so the capture is never visible on screen.
     * The feed is window-resolution with the pack's full visuals.
     */
    private static void captureAndSendShaderMode(Minecraft mc, Feed feed, String name,
                                                 NdiCameraBlockEntity.ViewState view, float fov, int wantedFps,
                                                 boolean ptz, double now) {
        lastShaderCapture = now;
        beginCapturingSource(name);
        try {
            renderViewShaderMode(mc, survivable(view), fov);
        } finally {
            endCapturingSource();
        }
        RenderTarget main = mc.getMainRenderTarget();
        captureTarget = main;
        // Declare the rate we can actually deliver under the shader-mode throttle, which all
        // watched cameras share: promising the configured fps while sending less reads as an
        // unreliable source to NDI monitors.
        int fps = Math.min(wantedFps, Math.max(1, (int) SHADER_CAPTURE_MAX_FPS / watchedCount));
        readAndSend(feed, name, fps, ptz, main.viewWidth, main.viewHeight);

        // Diagnostic: log what the capture actually contains, so a black-screen report
        // can be split into "capture black" vs "player frame black" from the log alone.
        if (now - lastFeedLumLog > 2.0) {
            lastFeedLumLog = now;
            feed.awaitSend();
            ByteBuffer buf = feed.sendBuffers[feed.sendIndex];
            long sum = 0;
            int samples = 0;
            int size = buf == null ? 0 : Math.min(buf.limit(), main.viewWidth * main.viewHeight * 4);
            for (int i = 0; i + 2 < size; i += 4097 * 4) {
                sum += (buf.get(i) & 0xFF) + (buf.get(i + 1) & 0xFF) + (buf.get(i + 2) & 0xFF);
                samples += 3;
            }
            LOGGER.info("[ndidisplays] shader-mode feed '{}' avg luminance {}/255",
                    feed.senderName, samples == 0 ? 0 : sum / samples);
        }
    }

    /**
     * The lean state swap for shader mode: only the camera itself is redirected. The
     * pack's pipeline and Embeddium's chunk renderer handle an arbitrary camera position
     * per render on their own — that is their normal job — so none of the vanilla
     * LevelRenderer bookkeeping from {@link #renderView} applies here.
     */
    private static void renderViewShaderMode(Minecraft mc, NdiCameraBlockEntity.ViewState view, float fov) {
        LocalPlayer player = mc.player;
        Level level = player.level();
        Camera camera = mc.gameRenderer.getMainCamera();

        Entity oldCameraEntity = mc.cameraEntity;
        float oldEyeHeight = camera.eyeHeight;
        float oldEyeHeightO = camera.eyeHeightOld;
        CameraType oldCameraType = mc.options.getCameraType();
        boolean oldRenderHand = mc.gameRenderer.renderHand;
        boolean oldRenderOutline = mc.gameRenderer.renderBlockOutline;

        Marker cameraEntity = new Marker(EntityType.MARKER, level);
        cameraEntity.setPos(view.pos());
        cameraEntity.xo = view.pos().x;
        cameraEntity.yo = view.pos().y;
        cameraEntity.zo = view.pos().z;
        cameraEntity.setYRot(view.yaw());
        cameraEntity.yRotO = view.yaw();
        cameraEntity.setXRot(view.pitch());
        cameraEntity.xRotO = view.pitch();

        mc.renderBuffers().bufferSource().endBatch();
        mc.gameRenderer.setRenderBlockOutline(false);
        mc.gameRenderer.setRenderHand(false);
        mc.options.setCameraType(CameraType.FIRST_PERSON);
        camera.eyeHeight = camera.eyeHeightOld = 0.0F;
        mc.cameraEntity = cameraEntity;
        capturing = true;
        shaderPass = true;
        dev.nano.ndidisplays.compat.ShaderMotion.setFilming(true);
        captureFov = fov;
        // Theatrical's beam queue is one static list drained per world render. This nested render
        // fills it, and anything left over would be drawn during the player's own frame carrying
        // capture-time state — the route by which a camera's framebuffer gets composited over the
        // player's screen while its beams vanish from the feed.
        java.util.List<Object> beamsSaved =
                dev.nano.ndidisplays.compat.theatrical.TheatricalCompat.LOADED
                        ? dev.nano.ndidisplays.compat.theatrical.TheatricalLazyQueue.isolate()
                        : null;
        mc.getMainRenderTarget().bindWrite(true);
        Object playerState = dev.nano.ndidisplays.compat.FrameState.cameraTurn();
        dev.nano.ndidisplays.compat.ShaderHistory.setAside();
        try {
            // The frame's real partial tick, not 1.0F: the eye already moved smoothly, but the
            // WORLD in the shot — a jib arm mid-sweep, a dolly rolling, entities — was
            // interpolated to whole game ticks, so everything animated in a feed stepped
            // at 20 Hz however fast the feed captured.
            mc.gameRenderer.renderLevel(framePartialTick, net.minecraft.Util.getNanos(), new PoseStack());
            // Flush every batched vertex INTO the capture before teardown. The buffer source is
            // one shared global; renderLevel does not always drain it fully when our target/chain
            // surgery has taken it down a different branch, and any straggler left here — a name
            // tag's text, an entity's quads — is drawn later in the PLAYER's frame with whatever
            // matrices happen to be current: giant screen-locked ghost geometry. The pixel-side
            // twins of this bug (Theatrical's beam queue, Shimmer's bloom queues) are isolated
            // above; this is the vertex side.
            mc.renderBuffers().bufferSource().endBatch();
            mc.renderBuffers().crumblingBufferSource().endBatch();
        } finally {
            dev.nano.ndidisplays.compat.FrameState.playerTurn(playerState);
            dev.nano.ndidisplays.compat.ShaderHistory.giveBack();
            if (beamsSaved != null) {
                dev.nano.ndidisplays.compat.theatrical.TheatricalLazyQueue.restore(beamsSaved);
            }
            capturing = false;
            shaderPass = false;
            dev.nano.ndidisplays.compat.ShaderMotion.setFilming(false);
            mc.cameraEntity = oldCameraEntity;
            cameraEntity.discard();
            mc.options.setCameraType(oldCameraType);
            mc.gameRenderer.setRenderBlockOutline(oldRenderOutline);
            mc.gameRenderer.setRenderHand(oldRenderHand);
            camera.eyeHeight = oldEyeHeight;
            camera.eyeHeightOld = oldEyeHeightO;
            Entity restored = oldCameraEntity == null ? player : oldCameraEntity;
            camera.setup(level, restored, !mc.options.getCameraType().isFirstPerson(),
                    mc.options.getCameraType().isMirrored(), 1.0F);
            mc.getMainRenderTarget().bindWrite(true);
        }
    }

    private static void captureAndSend(Minecraft mc, Feed feed) {
        NdiCameraBlockEntity be = feed.be;
        int width = be.getWidth();
        int height = be.getHeight();

        // Must be a real MainTarget: mods that post-process the "main" target
        // (e.g. Shimmer's bloom mixins) cast it to interfaces only MainTarget
        // implements, and they run inside our capture's renderLevel too.
        captureTarget = acquireCaptureTarget(width, height);

        NdiCameraBlockEntity.ViewState view = be.getViewState(framePartialTick);
        // Probe the viewport through the render stages of the frames we also dump.
        probeViewport = DEBUG_GEOMETRY
                && (feed.framesCaptured + 1 == 30 || (feed.framesCaptured + 1) % 300 == 0);
        if (DEBUG_GEOMETRY && feed.loggedGeometry != 2) {
            // One line per rig, twice, so a mis-framed feed can be checked against the real
            // world instead of guessed at from the picture: -Dndidisplays.debugCapture=true
            feed.loggedGeometry++;
            LOGGER.info("[ndidisplays] capture '{}' kind={} block={} eye=({}, {}, {}) yaw={} pitch={} fov={} | player=({}, {}, {}) eyeY={}",
                    be.getEffectiveSourceName(), be.getKind(), be.getBlockPos(),
                    String.format("%.3f", view.pos().x), String.format("%.3f", view.pos().y),
                    String.format("%.3f", view.pos().z),
                    String.format("%.1f", view.yaw()), String.format("%.1f", view.pitch()),
                    String.format("%.1f", be.getFov()),
                    String.format("%.3f", mc.player.getX()), String.format("%.3f", mc.player.getY()),
                    String.format("%.3f", mc.player.getZ()),
                    String.format("%.3f", mc.player.getEyeY()));
        }
        startTiming(feed);
        beginCapturingSource(be.getEffectiveSourceName());
        try {
            renderView(mc, view, be.getFov(), feed.chunks, ALL);
        } finally {
            endCapturingSource();
        }
        probeViewport = false;
        // Read back the region that was actually rendered. MainTarget.allocateAttachments
        // walks Dimension.listWithFallback and keeps the first size that allocates, so the
        // target's real dimensions are not guaranteed to be the ones we asked for.
        // Advertise the rate we are actually pacing at, so receivers see a source that keeps
        // its promise rather than one perpetually late for a 30 fps claim.
        readAndSend(feed, be.getEffectiveSourceName(), effectiveFps(be),
                be.getKind() == CameraKind.PTZ,
                captureTarget.viewWidth, captureTarget.viewHeight);
        if (DEBUG_GEOMETRY) {
            maybeDumpCapture(mc, feed, view, captureTarget.viewWidth, captureTarget.viewHeight);
        }
    }

    /**
     * Debug only: writes the exact frame that went to NDI as a PNG, together with one log
     * line holding the camera pose and every nearby entity's true position at that instant.
     * The pair lets a mis-framed feed be checked arithmetically (project entity through the
     * logged pose, compare against its pixel position) instead of guessed at from photos of
     * the wall — which also folds in the wall shader and stream latency.
     */
    private static void maybeDumpCapture(Minecraft mc, Feed feed,
                                         NdiCameraBlockEntity.ViewState view, int width, int height) {
        feed.framesCaptured++;
        if (feed.framesCaptured != 30 && feed.framesCaptured % 300 != 0) {
            return;
        }
        try {
            java.nio.file.Path dir = java.nio.file.Paths.get("capture-debug");
            java.nio.file.Files.createDirectories(dir);
            String safe = feed.be.getEffectiveSourceName().replaceAll("[^A-Za-z0-9._-]", "_");
            java.awt.image.BufferedImage img =
                    new java.awt.image.BufferedImage(width, height, java.awt.image.BufferedImage.TYPE_INT_RGB);
            feed.awaitSend();
            ByteBuffer buf = feed.sendBuffers[feed.sendIndex]; // top-down BGRA, exactly as sent
            for (int y = 0; y < height; y++) {
                for (int x = 0; x < width; x++) {
                    int i = (y * width + x) * 4;
                    img.setRGB(x, y, (buf.get(i + 2) & 0xFF) << 16
                            | (buf.get(i + 1) & 0xFF) << 8
                            | (buf.get(i) & 0xFF));
                }
            }
            java.io.File out = dir.resolve(safe + "-f" + feed.framesCaptured + ".png").toFile();
            javax.imageio.ImageIO.write(img, "png", out);
            StringBuilder entities = new StringBuilder();
            for (Entity e : mc.level.entitiesForRendering()) {
                if (e.position().distanceTo(view.pos()) < 40.0) {
                    entities.append(String.format("%s(%.2f, %.2f, %.2f) ",
                            e.getName().getString(), e.getX(), e.getY(), e.getZ()));
                }
            }
            LOGGER.info("[ndidisplays] capture dump {} | eye=({}, {}, {}) yaw={} pitch={} fov={} {}x{} | entities: {}",
                    out.getPath(),
                    String.format("%.3f", view.pos().x), String.format("%.3f", view.pos().y),
                    String.format("%.3f", view.pos().z),
                    String.format("%.2f", view.yaw()), String.format("%.2f", view.pitch()),
                    String.format("%.1f", feed.be.getFov()), width, height, entities);
        } catch (Throwable t) {
            LOGGER.warn("[ndidisplays] capture debug dump failed: {}", t.toString());
        }
    }

    @SuppressWarnings("unchecked")
    /**
     * A view the level renderer can survive. Minecraft steps the camera back "until the cube around
     * it is in view", which never becomes true for an angle that is not a number: the game hangs for
     * good. One bad value in a save or from a server would do it.
     */
    private static NdiCameraBlockEntity.ViewState survivable(NdiCameraBlockEntity.ViewState view) {
        Vec3 pos = view.pos();
        if (!inWorld(pos)) {
            throw new IllegalStateException("camera is outside the world at " + pos);
        }
        if (Float.isFinite(view.yaw()) && Float.isFinite(view.pitch())) {
            return view;
        }
        return new NdiCameraBlockEntity.ViewState(pos, Float.isFinite(view.yaw()) ? view.yaw() : 0.0F,
                Float.isFinite(view.pitch()) ? view.pitch() : 0.0F);
    }

    private static boolean inWorld(Vec3 pos) {
        double edge = 3.0E7;
        return Math.abs(pos.x) <= edge && Math.abs(pos.y) <= edge && Math.abs(pos.z) <= edge;
    }

    /**
     * @param chunks what this viewpoint could see last time, see {@link CameraChunks}
     * @param reach  how far away a section may be, in blocks, to be drawn
     */
    private static void renderView(Minecraft mc, NdiCameraBlockEntity.ViewState wanted, float wantedFov,
                                   CameraChunks chunks, double reach) {
        NdiCameraBlockEntity.ViewState view = survivable(wanted);
        float fov = dev.nano.ndidisplays.block.Clamps.f(wantedFov, 1.0F, 170.0F, 70.0F);
        LocalPlayer player = mc.player;
        Level level = player.level();
        LevelRenderer lr = mc.levelRenderer;
        Camera camera = mc.gameRenderer.getMainCamera();
        Window window = mc.getWindow();

        // --- save state
        Entity oldCameraEntity = mc.cameraEntity;
        int oldWidth = window.getWidth();
        int oldHeight = window.getHeight();
        float oldEyeHeight = camera.eyeHeight;
        float oldEyeHeightO = camera.eyeHeightOld;
        CameraType oldCameraType = mc.options.getCameraType();
        boolean oldRenderHand = mc.gameRenderer.renderHand;
        boolean oldRenderOutline = mc.gameRenderer.renderBlockOutline;
        RenderTarget oldMainTarget = mc.mainRenderTarget;
        RenderTarget oldEntityOutline = lr.entityTarget;
        RenderTarget oldTranslucent = lr.translucentTarget;
        RenderTarget oldItemEntity = lr.itemEntityTarget;
        RenderTarget oldWeather = lr.weatherTarget;
        RenderTarget oldParticles = lr.particlesTarget;
        RenderTarget oldClouds = lr.cloudsTarget;
        PostChain oldTransparency = lr.transparencyChain;
        int oldLastChunkX = lr.lastCameraChunkX;
        int oldLastChunkY = lr.lastCameraChunkY;
        int oldLastChunkZ = lr.lastCameraChunkZ;
        // The state setupRender consults to decide whether to rebuild the shared chunk
        // graph. All of it has to be restored, or the player's next frame sees the camera's
        // cell in prevCam* and schedules a full rebuild — every frame, forever.
        double oldPrevCamX = lr.prevCamX;
        double oldPrevCamY = lr.prevCamY;
        double oldPrevCamZ = lr.prevCamZ;
        boolean oldNeedsFullUpdate = lr.needsFullRenderChunkUpdate;
        double oldSortX = lr.xTransparentOld;
        double oldSortY = lr.yTransparentOld;
        double oldSortZ = lr.zTransparentOld;
        var oldGraphics = mc.options.graphicsMode().get();
        settleChunkGraph(lr);
        var oldViewArea = lr.viewArea;
        long oldNextFullUpdate = lr.nextFullUpdateMillis.getAndSet(0L);
        LevelRenderer.RenderChunkStorage oldChunkStorage = lr.renderChunkStorage.get();
        LevelRenderer.RenderChunkStorage cameraStorage = null;
        ObjectArrayList<LevelRenderer.RenderChunkInfo> oldVisible =
                (ObjectArrayList<LevelRenderer.RenderChunkInfo>) lr.renderChunksInFrustum.clone();

        Marker cameraEntity = new Marker(EntityType.MARKER, level);
        cameraEntity.setPos(view.pos());
        cameraEntity.xo = view.pos().x;
        cameraEntity.yo = view.pos().y;
        cameraEntity.zo = view.pos().z;
        cameraEntity.setYRot(view.yaw());
        cameraEntity.yRotO = view.yaw();
        cameraEntity.setXRot(view.pitch());
        cameraEntity.xRotO = view.pitch();

        // Everything from here on mutates shared render state, so it all sits inside the one
        // try whose finally puts that state back. The setup used to run ahead of the try, and a
        // failure in it (a compat hook throwing on a client without that mod) left the game
        // rendering into the camera's buffer at the camera's size — for good.
        boolean[] shimmerSaved = null;
        Object bloomSaved = null;
        Boolean bloomFlag = null;
        java.util.List<Object> beamsSaved = null;
        Object playerState = dev.nano.ndidisplays.compat.FrameState.cameraTurn();
        try {
        mc.renderBuffers().bufferSource().endBatch();
        mc.gameRenderer.setRenderBlockOutline(false);
        mc.gameRenderer.setRenderHand(false);
        // NOTE: never use panoramic mode here — getFov() early-returns 90 degrees in
        // panoramic mode BEFORE the Forge FOV event fires, which would lock every
        // feed to ultra-wide and disable the zoom override. Bobbing/hurt-tilt are
        // already impossible because the capture camera entity is a Marker.
        window.setWidth(captureTarget.width);
        window.setHeight(captureTarget.height);
        mc.options.setCameraType(CameraType.FIRST_PERSON);
        camera.eyeHeight = camera.eyeHeightOld = 0.0F;
        mc.cameraEntity = cameraEntity;
        // The entity-outline target must go too, not just the Fabulous targets: renderLevel
        // clears it before the entity loop whenever outlines are enabled, and clear() runs
        // bindWrite(true) — which sets the GL viewport to that target's size (the real
        // window) — before main is re-bound with bindWrite(false), which does NOT reset the
        // viewport. Vanilla never notices because both targets are window-sized; in a
        // capture they differ, so every entity rendered after that point was drawn through
        // a window-sized viewport into the capture target: entities (and everything after
        // them) landed displaced and scaled by the window/capture size ratio.
        lr.entityTarget = null;
        // A capture renders as Fancy, whatever the player uses. Fabulous draws translucents, dropped
        // items, particles and weather into targets of their own, which vanilla clears mid-render
        // and then composites at window size; pointing those at the capture instead let the clears
        // wipe the whole feed to solid white. The field is set directly: set() would run the
        // option's listener and rebuild the world's chunks.
        if (Minecraft.useShaderTransparency()) {
            mc.options.graphicsMode().value = net.minecraft.client.GraphicsStatus.FANCY;
        }
        lr.translucentTarget = null;
        lr.itemEntityTarget = null;
        lr.particlesTarget = null;
        lr.weatherTarget = null;
        lr.cloudsTarget = null;
        lr.transparencyChain = null;
        // Do NOT touch lastCameraChunk* here. setupRender compares those against
        // minecraft.player's position, not the camera's, so writing the camera's section
        // into them does not stop re-centring — it guarantees a mismatch and forces a
        // viewArea.repositionCamera() sweep over the entire chunk grid on every capture.
        // Left alone they already match the player, so the sweep is skipped.
        //
        // Instead pin the fields that actually gate a rebuild: claim the camera's own
        // cell as "already seen" and clear the pending flag, so our capture never
        // schedules a full render-chunk BFS or swaps the shared RenderChunkStorage out
        // from under the player.
        //
        // That pinned storage, however, is the PLAYER's: vanilla re-floods the graph from
        // minecraft.player (setupRender reads player.getX/Y/Z), and applyFrustum only ever
        // culls the node set that flood reached. A rig aimed at anything the operator's own
        // view had not reached — the back of the stage, a truss over the booth, terrain behind
        // a wall — therefore drew the sky and nothing else. The set is replaced below with one
        // built from the camera before the capture renders, so the frustum cull that runs
        // inside renderLevel still does the exact clipping, but over terrain the camera can
        // see instead of terrain the player could.
        lr.prevCamX = Math.floor(view.pos().x / 8.0);
        lr.prevCamY = Math.floor(view.pos().y / 8.0);
        lr.prevCamZ = Math.floor(view.pos().z / 8.0);
        // Glass and water are sorted for the player. Sorting them for every camera as well, and for
        // the player again after it, kept the chunk builders busy all the time.
        lr.xTransparentOld = view.pos().x;
        lr.yTransparentOld = view.pos().y;
        lr.zTransparentOld = view.pos().z;
        lr.needsFullRenderChunkUpdate = false;
        lr.needsFrustumUpdate.set(true); // rebuild visible set for the camera frustum
        // Embeddium keeps sections of its own and looks for what the camera sees by itself.
        cameraStorage = EMBEDDIUM ? null
                : chunks.at(lr, level, view.pos(), reach, GLFW.glfwGetTime());
        if (cameraStorage != null) {
            lr.renderChunkStorage.set(cameraStorage);
        }
        boolean sameFrame = chunks.reuseFrame(lr, cameraStorage, view.pos(), view.yaw(), view.pitch(), fov,
                captureTarget.width / (double) captureTarget.height);
        if (sameFrame) {
            // setupRender also looks for a change of direction, in steps of two degrees
            lr.needsFrustumUpdate.set(false);
            lr.prevCamRotX = Math.floor(view.pitch() / 2.0F);
            lr.prevCamRotY = Math.floor(view.yaw() / 2.0F);
        }

        capturing = true;
        healUntil = System.nanoTime() + HEAL_NANOS;
        captureFov = fov;
        captureTarget.clear(Minecraft.ON_OSX);
        captureTarget.bindWrite(true);
        mc.mainRenderTarget = captureTarget;
        // Shimmer's post passes composite against the real screen framebuffer;
        // inside a capture they would paste the player's HUD frame into the feed.
        // Every ShimmerCompat call is gated on SHIMMER_LOADED, including the ones whose bodies
        // guard themselves: merely linking the class fails without Shimmer on the classpath.
        boolean shimmer = dev.nano.ndidisplays.client.render.LedWallRenderer.SHIMMER_LOADED;
        shimmerSaved = shimmer
                ? dev.nano.ndidisplays.client.render.ShimmerCompat.suppressPostChains()
                : null;
        // Shimmer queues bloom draws the way Theatrical queues beams: a list of callbacks drained
        // when the post chain runs. Emissive geometry queued during this capture would be drawn in
        // the player's frame with the RIG camera's matrices baked in — the camera's lights and lit
        // windows painted across the player's sky as a translucent ghost. Suppressing the chain
        // stops the capture PROCESSING bloom, not queueing it, so the queue must be isolated too.
        bloomSaved = shimmer
                ? dev.nano.ndidisplays.client.render.ShimmerCompat.isolateBloomQueues() : null;
        // And Shimmer's bloom off entirely: its post targets copy from the main render target,
        // which during this capture is the camera's, so stale camera pixels could otherwise be
        // composited into the player's frame afterwards.
        bloomFlag = shimmer
                ? dev.nano.ndidisplays.client.render.ShimmerCompat.suppressBloomFilter() : null;
        // Shimmer's post targets attach main's own textures; point them at the camera's buffer
        // for the duration, so anything its hooks still draw lands in the feed, not the screen.
        if (shimmer) {
            dev.nano.ndidisplays.client.render.ShimmerCompat.hookPostTargets(captureTarget);
            captureTarget.bindWrite(true);
        }
        // Same hazard, different mod: see TheatricalLazyQueue. A beam queued inside this capture
        // and drawn in the player's frame samples whatever target was current when it was queued.
        beamsSaved =
                dev.nano.ndidisplays.compat.theatrical.TheatricalCompat.LOADED
                        ? dev.nano.ndidisplays.compat.theatrical.TheatricalLazyQueue.isolate()
                        : null;
        // Embeddium's equivalent of the chunk-graph pin above: without it, every capture
        // triggers two full synchronous occlusion re-culls (rig view, then player again).
        dev.nano.ndidisplays.client.render.EmbeddiumCompat.pinCamera(view.pos(), view.pitch(), view.yaw());

            // The frame's real partial tick, not 1.0F: the eye already moved smoothly, but the
            // WORLD in the shot — a jib arm mid-sweep, a dolly rolling, entities — was
            // interpolated to whole game ticks, so everything animated in a feed stepped
            // at 20 Hz however fast the feed captured.
            mc.gameRenderer.renderLevel(framePartialTick, net.minecraft.Util.getNanos(), new PoseStack());
            if (!sameFrame && cameraStorage != null && lr.viewArea == oldViewArea) {
                chunks.keepFrame(lr);
            }
            // Flush every batched vertex INTO the capture before teardown. The buffer source is
            // one shared global; renderLevel does not always drain it fully when our target/chain
            // surgery has taken it down a different branch, and any straggler left here — a name
            // tag's text, an entity's quads — is drawn later in the PLAYER's frame with whatever
            // matrices happen to be current: giant screen-locked ghost geometry. The pixel-side
            // twins of this bug (Theatrical's beam queue, Shimmer's bloom queues) are isolated
            // above; this is the vertex side.
            mc.renderBuffers().bufferSource().endBatch();
            mc.renderBuffers().crumblingBufferSource().endBatch();
            if (DEBUG_GEOMETRY && probeViewport) {
                // The Camera object still holds whatever pose the capture actually rendered
                // with — comparing it against the requested view catches any drift injected
                // by camera.setup / event handlers between our numbers and the real pass.
                LOGGER.info("[ndidisplays] capture actual camera pos=({}, {}, {}) yaw={} pitch={} | requested eye=({}, {}, {}) yaw={} pitch={}",
                        String.format("%.3f", camera.getPosition().x),
                        String.format("%.3f", camera.getPosition().y),
                        String.format("%.3f", camera.getPosition().z),
                        String.format("%.2f", camera.getYRot()), String.format("%.2f", camera.getXRot()),
                        String.format("%.3f", view.pos().x), String.format("%.3f", view.pos().y),
                        String.format("%.3f", view.pos().z),
                        String.format("%.2f", view.yaw()), String.format("%.2f", view.pitch()));
            }
        } finally {
            dev.nano.ndidisplays.compat.FrameState.playerTurn(playerState);
            dev.nano.ndidisplays.client.render.EmbeddiumCompat.restoreCamera();
            if (shimmerSaved != null) {
                dev.nano.ndidisplays.client.render.ShimmerCompat.restorePostChains(shimmerSaved);
            }
            if (bloomSaved != null) {
                dev.nano.ndidisplays.client.render.ShimmerCompat.restoreBloomQueues(bloomSaved);
            }
            if (bloomFlag != null) {
                dev.nano.ndidisplays.client.render.ShimmerCompat.restoreBloomFilter(bloomFlag);
            }
            if (beamsSaved != null) {
                dev.nano.ndidisplays.compat.theatrical.TheatricalLazyQueue.restore(beamsSaved);
            }
            capturing = false;
            if (lr.viewArea != oldViewArea) {
                chunks.forgetFrame();
            }
            captureTarget.unbindWrite();

            // --- restore state
            mc.mainRenderTarget = oldMainTarget;
            mc.cameraEntity = oldCameraEntity;
            cameraEntity.discard();
            window.setWidth(oldWidth);
            window.setHeight(oldHeight);
            mc.options.setCameraType(oldCameraType);
            mc.gameRenderer.setRenderBlockOutline(oldRenderOutline);
            mc.gameRenderer.setRenderHand(oldRenderHand);
            camera.eyeHeight = oldEyeHeight;
            camera.eyeHeightOld = oldEyeHeightO;
            mc.options.graphicsMode().value = oldGraphics;
            lr.entityTarget = oldEntityOutline;
            lr.translucentTarget = oldTranslucent;
            lr.itemEntityTarget = oldItemEntity;
            lr.weatherTarget = oldWeather;
            lr.particlesTarget = oldParticles;
            lr.cloudsTarget = oldClouds;
            lr.transparencyChain = oldTransparency;
            lr.lastCameraChunkX = oldLastChunkX;
            lr.lastCameraChunkY = oldLastChunkY;
            lr.lastCameraChunkZ = oldLastChunkZ;
            lr.prevCamX = oldPrevCamX;
            lr.prevCamY = oldPrevCamY;
            lr.prevCamZ = oldPrevCamZ;
            lr.xTransparentOld = oldSortX;
            lr.yTransparentOld = oldSortY;
            lr.zTransparentOld = oldSortZ;
            lr.nextFullUpdateMillis.compareAndSet(0L, oldNextFullUpdate);
            if (lr.viewArea == oldViewArea) {
                lr.needsFullRenderChunkUpdate = oldNeedsFullUpdate;
                // Only replace what this capture installed: a flood finishing on its worker
                // thread meanwhile has published a newer set for the player.
                lr.renderChunkStorage.compareAndSet(
                        cameraStorage == null ? oldChunkStorage : cameraStorage, oldChunkStorage);
                lr.renderChunksInFrustum.clear();
                lr.renderChunksInFrustum.addAll(oldVisible);
            } else {
                // The render distance changed and this capture was the first to notice, so vanilla
                // rebuilt the whole grid inside it. The saved sets belong to the old, differently
                // sized one; putting them back is the ArrayIndexOutOfBoundsException in
                // RenderInfoMap.put. Let the player's frame flood the new grid, and re-centre it:
                // it was laid out around the camera.
                lr.needsFullRenderChunkUpdate = true;
                lr.lastCameraChunkX = Integer.MIN_VALUE;
            }
            lr.needsFrustumUpdate.set(true); // next main frame re-applies the player frustum
            Entity restored = oldCameraEntity == null ? player : oldCameraEntity;
            camera.setup(level, restored, !mc.options.getCameraType().isFirstPerson(),
                    mc.options.getCameraType().isMirrored(), 1.0F);
            // Back to the real screen, including any post target Shimmer created mid-capture.
            if (dev.nano.ndidisplays.client.render.LedWallRenderer.SHIMMER_LOADED) {
                dev.nano.ndidisplays.client.render.ShimmerCompat.hookPostTargets(oldMainTarget);
            }
            mc.getMainRenderTarget().bindWrite(true);

        }
    }

    /**
     * Leaves the player's chunk graph in a state a capture can borrow.
     *
     * The flood that rebuilds it runs on a worker thread and reads the one shared {@link Camera};
     * started for the player and still running when a capture moves that camera, it floods from the
     * rig and the player's next frames miss whatever the rig could not reach. It takes a few
     * milliseconds and only runs when the player crosses into a new cell, so wait it out.
     */
    private static void settleChunkGraph(LevelRenderer lr) {
        if (!(lr.recentlyCompiledChunks instanceof PlayerOnlyQueue)) {
            var queue = new PlayerOnlyQueue();
            lr.recentlyCompiledChunks.drainTo(queue);
            lr.recentlyCompiledChunks = queue;
        }
        var flood = lr.lastFullRenderChunkUpdate;
        if (flood != null && !flood.isDone()) {
            try {
                flood.get(50, java.util.concurrent.TimeUnit.MILLISECONDS);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            } catch (java.util.concurrent.ExecutionException | java.util.concurrent.TimeoutException e) {
                // Vanilla reports a failed flood itself; a slow one is worth one odd frame.
            }
        }
    }

    /**
     * Freshly built sections waiting to be linked into the player's graph. Reads as empty during a
     * capture: setupRender drains it into whichever graph is installed, and the camera's is thrown
     * away afterwards.
     */
    private static final class PlayerOnlyQueue extends java.util.concurrent.LinkedBlockingQueue<
            net.minecraft.client.renderer.chunk.ChunkRenderDispatcher.RenderChunk> {
        @Override
        public boolean isEmpty() {
            return capturing || super.isEmpty();
        }

        @Override
        public boolean add(net.minecraft.client.renderer.chunk.ChunkRenderDispatcher.RenderChunk chunk) {
            CameraChunks.BUILT.incrementAndGet();
            return super.add(chunk);
        }
    }

    /**
     * Two-phase capture readback. Phase 1 (here): queue an asynchronous copy of the
     * capture target into the feed's pixel-pack buffer — returns without waiting for
     * the GPU. Phase 2 ({@link #startSending}) follows as soon as the GPU has
     * finished, and does the map + send. Only for a feed with {@link Feed#hasRoom}. The old
     * synchronous glReadPixels stalled the render thread until the whole capture
     * render completed, on every captured frame — the main source of camera lag.
     */
    private static void readAndSend(Feed feed, String name, int fps, boolean ptz, int width, int height) {
        ensureSender(feed, name, ptz, width, height, fps);
        int size = width * height * 4;
        Readback readback = feed.timed != null ? feed.timed : feed.freeReadback();
        if (readback.pbo == 0) {
            readback.pbo = GL15C.glGenBuffers();
            readback.capacity = 0;
        }
        GL15C.glBindBuffer(GL21C.GL_PIXEL_PACK_BUFFER, readback.pbo);
        if (readback.capacity < size) {
            GL15C.glBufferData(GL21C.GL_PIXEL_PACK_BUFFER, size, GL15C.GL_STREAM_READ);
            readback.capacity = size;
        }

        // glReadPixels, not glGetTexImage: it writes exactly the requested rectangle,
        // where glGetTexImage writes the whole (possibly larger) texture level. Every
        // pack parameter that affects the write is set explicitly — a stale non-zero
        // PACK_ROW_LENGTH or PACK_SKIP_ROWS inherited from other code would overrun.
        GlStateManager._glBindFramebuffer(GL30C.GL_READ_FRAMEBUFFER, captureTarget.frameBufferId);
        GL11C.glPixelStorei(GL11C.GL_PACK_ROW_LENGTH, 0);
        GL11C.glPixelStorei(GL11C.GL_PACK_SKIP_ROWS, 0);
        GL11C.glPixelStorei(GL11C.GL_PACK_SKIP_PIXELS, 0);
        GL11C.glPixelStorei(GL11C.GL_PACK_ALIGNMENT, 4);
        GL11C.glReadPixels(0, 0, width, height, GL12C.GL_BGRA, GL11C.GL_UNSIGNED_BYTE, 0L);
        GlStateManager._glBindFramebuffer(GL30C.GL_READ_FRAMEBUFFER, 0);
        GL15C.glBindBuffer(GL21C.GL_PIXEL_PACK_BUFFER, 0);

        readback.wasTimed = feed.timed != null;
        if (readback.wasTimed) {
            org.lwjgl.opengl.ARBTimerQuery.glQueryCounter(readback.endQuery,
                    org.lwjgl.opengl.ARBTimerQuery.GL_TIMESTAMP);
            feed.timed = null;
        }
        readback.dropFence();
        readback.fence = org.lwjgl.opengl.GL32C.glFenceSync(org.lwjgl.opengl.GL32C.GL_SYNC_GPU_COMMANDS_COMPLETE, 0);
        readback.width = width;
        readback.height = height;
        readback.fps = fps;
        feed.queued.add(readback);
    }

    /**
     * Notes when the graphics card begins on this feed's next picture; {@link #readAndSend} notes
     * the end. Timestamps rather than an elapsed-time query, which cannot run inside the one the
     * debug screen keeps open.
     */
    private static void startTiming(Feed feed) {
        feed.timed = null;
        var caps = org.lwjgl.opengl.GL.getCapabilities();
        if (!caps.OpenGL33 && !caps.GL_ARB_timer_query) {
            return;
        }
        Readback readback = feed.freeReadback();
        if (readback.startQuery == 0) {
            readback.startQuery = GL15C.glGenQueries();
            readback.endQuery = GL15C.glGenQueries();
        }
        org.lwjgl.opengl.ARBTimerQuery.glQueryCounter(readback.startQuery,
                org.lwjgl.opengl.ARBTimerQuery.GL_TIMESTAMP);
        feed.timed = readback;
    }

    /** Only once the readback's fence has passed, so that the answer is there without waiting. */
    private static void finishTiming(Readback readback) {
        if (!readback.wasTimed) {
            return;
        }
        readback.wasTimed = false;
        if (GL15C.glGetQueryObjecti(readback.endQuery, GL15C.GL_QUERY_RESULT_AVAILABLE) == 0) {
            return;
        }
        long nanos = org.lwjgl.opengl.ARBTimerQuery.glGetQueryObjecti64(readback.endQuery, GL15C.GL_QUERY_RESULT)
                - org.lwjgl.opengl.ARBTimerQuery.glGetQueryObjecti64(readback.startQuery, GL15C.GL_QUERY_RESULT);
        // Some drivers have the query but no clock behind it.
        if (nanos > 0L && nanos < 500_000_000L) {
            captureGpuMsAvg += (nanos / 1_000_000.0 - captureGpuMsAvg) * 0.1;
        }
    }

    /** Sends every picture the graphics card has finished since the last frame. */
    private static void sendFinished() {
        for (Map<?, Feed> feeds : List.of(FEEDS, DRONE_FEEDS, ACTIVE_CAM_FEEDS, WEB_FEEDS, COMPUTER_FEEDS,
                SWITCHER_FEEDS)) {
            for (Feed feed : feeds.values()) {
                sendIfFinished(feed);
            }
        }
        if (handheldFeed != null) {
            sendIfFinished(handheldFeed);
        }
    }

    private static void sendIfFinished(Feed feed) {
        if (feed.sending != null && feed.sending.isDone()) {
            feed.awaitSend();
        }
        Readback next = feed.queued.peek();
        if (next != null && feed.sending == null
                && org.lwjgl.opengl.GL32C.glClientWaitSync(next.fence, 0, 0L)
                        != org.lwjgl.opengl.GL32C.GL_TIMEOUT_EXPIRED) {
            feed.queued.remove();
            finishTiming(next);
            startSending(feed, next);
        }
    }

    /**
     * Phase 2: maps the previously queued readback and leaves the copying and sending to another
     * thread. The buffer stays mapped until {@link Feed#awaitSend} has seen that through.
     */
    private static void startSending(Feed feed, Readback readback) {
        readback.dropFence();
        if (feed.sender == null) {
            return; // taken off air meanwhile
        }
        int width = readback.width;
        int height = readback.height;
        int fps = readback.fps;
        int size = width * height * 4;

        GL15C.glBindBuffer(GL21C.GL_PIXEL_PACK_BUFFER, readback.pbo);
        ByteBuffer mapped = GL15C.glMapBuffer(GL21C.GL_PIXEL_PACK_BUFFER, GL15C.GL_READ_ONLY);
        if (mapped == null || mapped.capacity() < size) {
            GL15C.glUnmapBuffer(GL21C.GL_PIXEL_PACK_BUFFER);
            GL15C.glBindBuffer(GL21C.GL_PIXEL_PACK_BUFFER, 0);
            return;
        }
        GL15C.glBindBuffer(GL21C.GL_PIXEL_PACK_BUFFER, 0);

        ByteBuffer sendBuffer = feed.stagingBuffer(size);
        DevolaySender sender = feed.sender;
        feed.sendingFrom = readback;
        feed.sending = SENDERS.submit(() -> {
            // GL rows are bottom-up; flip to top-down for NDI while copying out of the map.
            int stride = width * 4;
            sendBuffer.clear();
            for (int y = 0; y < height; y++) {
                int srcRow = (height - 1 - y) * stride;
                mapped.limit(srcRow + stride).position(srcRow);
                sendBuffer.put(mapped);
            }
            sendBuffer.flip();
            try (DevolayVideoFrame frame = new DevolayVideoFrame()) {
                frame.setResolution(width, height);
                // BGRX, not BGRA: the pixels come straight out of Minecraft's framebuffer,
                // whose alpha channel is meaningless leftovers from blended sky/translucency.
                // The screen never reads it, but NDI receivers honour alpha and rendered the
                // feed with transparent holes. BGRX is the same layout with alpha ignored.
                frame.setFourCCType(DevolayFrameFourCCType.BGRX);
                frame.setLineStride(stride);
                frame.setFrameRate(fps, 1);
                frame.setData(sendBuffer);
                // Async: returns immediately; NDI reads the buffer until the next async
                // submit on this sender, which by then targets the other buffer of the pair.
                sender.sendVideoFrameAsync(frame);
            }
        });
    }
}
