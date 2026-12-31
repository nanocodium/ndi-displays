package dev.nano.ndidisplays.client.relay;

import com.mojang.logging.LogUtils;
import dev.nano.ndidisplays.ClientConfig;
import dev.nano.ndidisplays.client.ndi.NdiManager;
import dev.nano.ndidisplays.client.ndi.NdiStream;
import dev.nano.ndidisplays.net.NetworkHandler;
import dev.nano.ndidisplays.net.RelayAckPacket;
import dev.nano.ndidisplays.net.RelayAudioPacket;
import dev.nano.ndidisplays.net.RelayChunkPacket;
import dev.nano.ndidisplays.net.RelayOfferPacket;
import dev.nano.ndidisplays.net.RelaySubscribePacket;
import dev.nano.ndidisplays.relay.RelayAudio;
import dev.nano.ndidisplays.relay.RelayAudioFeed;
import dev.nano.ndidisplays.relay.RelayBudget;
import dev.nano.ndidisplays.relay.RelayCodec;
import dev.nano.ndidisplays.relay.RelayEncoder;
import dev.nano.ndidisplays.relay.RelayPacer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientPacketListener;
import org.slf4j.Logger;

import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Client half of the NDI relay.
 *
 * Viewer side: knows which sources the server can relay, tells the server which of them this
 * client is drawing, turns incoming JPEG slices back into frames for the walls, and acknowledges
 * each whole frame so the server can pace the next ones to this link. Feeder side: when the
 * server asks, uploads one of this machine's local NDI sources, at the frame size the server's
 * viewers can take and paced by the server's own acknowledgements.
 */
public final class RelayClient {

    private static final Logger LOGGER = LogUtils.getLogger();
    private static final long SUBSCRIBE_KEEPALIVE_MS = 4_000;
    private static final long OFFER_KEEPALIVE_MS = 30_000;

    private static volatile boolean enabled;
    private static volatile List<String> catalog = List.of();

    private static List<String> lastSubscription = List.of();
    private static List<String> lastHeard = List.of();
    private static long lastSubscribeAt;
    private static List<String> lastOffer = null;
    private static long lastOfferAt;
    private static int tickCounter;

    private static final Map<String, Uploader> UPLOADERS = new ConcurrentHashMap<>();

    /** For the tests, where one client has to be both ends of the relay. */
    private static final boolean SELF_FEED = Boolean.getBoolean("ndidisplays.relaySelfFeed");

    private RelayClient() {
    }

    // ---- catalog ---------------------------------------------------------------------------

    public static void onCatalog(boolean on, List<String> names) {
        enabled = on;
        catalog = List.copyOf(names);
    }

    private static boolean modeAllows() {
        try {
            return ClientConfig.RELAY_MODE.get() != ClientConfig.RelayMode.OFF;
        } catch (Throwable notLoaded) {
            return true;
        }
    }

    private static boolean preferRelay() {
        try {
            return ClientConfig.RELAY_MODE.get() == ClientConfig.RelayMode.ALWAYS;
        } catch (Throwable notLoaded) {
            return false;
        }
    }

    /** Whether the server relay is usable on this connection. */
    public static boolean isActive() {
        return enabled && modeAllows();
    }

    /** Relayable source names, for the pickers. Empty when the relay is off. */
    public static List<String> catalog() {
        return isActive() ? catalog : List.of();
    }

    /** Catalog entry for a requested name, by the rule local receivers connect with. */
    private static String resolve(String name) {
        List<String> names = catalog;
        int at = NdiManager.match(names, name);
        return at < 0 ? null : names.get(at);
    }

    /**
     * The relay source a wall asking for {@code name} should draw from, or null to receive
     * locally. In AUTO mode a source this machine sees is only relayed
     * when it cannot keep up with it, see {@link RelayChoice}.
     */
    public static String relayNameFor(String name) {
        if (name == null || name.isBlank() || !isActive()) {
            return null;
        }
        String resolved = resolve(name);
        if (resolved == null) {
            return null;
        }
        // A source this machine shares itself is always drawn locally: subscribing to it as
        // well would make the server pick us as its feeder and send our own frames back.
        if (!SELF_FEED && shares() && NdiManager.isAvailable() && NdiManager.hasLocalSource(name)) {
            return null;
        }
        if (!preferRelay() && NdiManager.isAvailable()
                && (!NdiManager.localDiscoveryReady() || NdiManager.hasLocalSource(name) && !RelayChoice.prefersRelay(name))) {
            return null;
        }
        return resolved;
    }

    /** Once a second for every wall's source: counts its pictures while the choice is open. */
    public static void watch(String name, NdiStream stream, long now) {
        if (stream.isRelayed()) {
            RelayChoice.relayed(name, now, stream.getCreatedAt(), stream.framesReceived());
        } else if (isActive() && !preferRelay() && resolve(name) != null && NdiManager.hasLocalSource(name)
                && (SELF_FEED || !shares())) {
            RelayChoice.direct(name, now, stream.getCreatedAt(), stream.framesReceived(), stream.sourceFps());
        }
    }

    // ---- periodic work (client thread) -----------------------------------------------------

    public static void tick() {
        if (++tickCounter < 10) {
            return;
        }
        tickCounter = 0;
        ClientPacketListener connection = Minecraft.getInstance().getConnection();
        if (connection == null) {
            return;
        }
        long now = System.currentTimeMillis();

        List<String> subscription = new ArrayList<>(new TreeSet<>(NdiManager.relayedNames()));
        if (subscription.size() > RelaySubscribePacket.MAX_SUBSCRIPTIONS) {
            subscription = subscription.subList(0, RelaySubscribePacket.MAX_SUBSCRIPTIONS);
        }
        List<String> heard = new ArrayList<>(new TreeSet<>(NdiManager.relayedNamesHeard()));
        heard.retainAll(subscription);
        if (!subscription.equals(lastSubscription) || !heard.equals(lastHeard)
                || (!subscription.isEmpty() && now - lastSubscribeAt > SUBSCRIBE_KEEPALIVE_MS)) {
            lastSubscription = List.copyOf(subscription);
            lastHeard = List.copyOf(heard);
            lastSubscribeAt = now;
            NetworkHandler.CHANNEL.sendToServer(new RelaySubscribePacket(lastSubscription, lastHeard));
        }

        List<String> offer = shares() && NdiManager.isAvailable()
                ? new ArrayList<>(new TreeSet<>(NdiManager.getLocalSourceNames()))
                : List.of();
        if (!offer.equals(lastOffer) || now - lastOfferAt > OFFER_KEEPALIVE_MS) {
            lastOffer = List.copyOf(offer);
            lastOfferAt = now;
            NetworkHandler.CHANNEL.sendToServer(new RelayOfferPacket(lastOffer));
        }
        if (offer.isEmpty() && !UPLOADERS.isEmpty()) {
            stopAllUploads();
        }
    }

    private static boolean shares() {
        ClientConfig.ShareMode mode;
        try {
            mode = ClientConfig.RELAY_SHARE.get();
        } catch (Throwable notLoaded) {
            return false;
        }
        return switch (mode) {
            case ALWAYS -> true;
            case NEVER -> false;
            case AUTO -> Minecraft.getInstance().hasSingleplayerServer();
        };
    }

    /** Logout or world change: forget everything about the last server. */
    public static void clear() {
        enabled = false;
        catalog = List.of();
        lastSubscription = List.of();
        lastHeard = List.of();
        lastOffer = null;
        stopAllUploads();
        RelayChoice.clear();
        ASSEMBLIES.clear();
        PENDING.clear();
    }

    private static void stopAllUploads() {
        UPLOADERS.values().forEach(u -> u.running = false);
        UPLOADERS.clear();
    }

    // ---- feeder side -----------------------------------------------------------------------

    public static void onUploadRequest(String name, boolean active, int maxWidth, int fps, float quality, int budget,
                                       boolean audio) {
        if (active && shares()) {
            Uploader current = UPLOADERS.get(name);
            if (current != null && current.running) {
                // Same upload, new format or frame budget: keep the thread and its encoder.
                current.configure(maxWidth, fps, quality, budget);
                current.audio = audio;
                return;
            }
            Uploader uploader = new Uploader(name, maxWidth, fps, quality, budget);
            uploader.audio = audio;
            UPLOADERS.put(name, uploader);
            return;
        }
        Uploader old = UPLOADERS.remove(name);
        if (old != null) {
            old.running = false;
        }
    }

    /** The server has a whole uploaded frame. */
    public static void onUploadAck(String name, int frameId) {
        Uploader uploader = UPLOADERS.get(name);
        if (uploader != null) {
            uploader.pacer.ack(System.currentTimeMillis(), frameId);
        }
    }

    /**
     * Uploads one local source in the server's format. Frames go out only while this machine's
     * own link to the server has no queue, judged from the server's acknowledgements, and are
     * sized to the smaller of the server's budget (what the viewers can take) and this link's.
     */
    private static final class Uploader implements Runnable {
        private static final long REPORT_MS = 500;

        private final String name;
        private volatile int maxWidth;
        private volatile int fps;
        private volatile float quality;
        /** Bytes per frame the server's viewers can take; 0 for no limit. */
        private volatile int serverBudget;
        final RelayPacer pacer = new RelayPacer();
        /** Bytes per frame this machine's own upload can take. */
        private final RelayBudget linkBudget = new RelayBudget();
        volatile boolean running = true;
        /** Whether somebody can hear it. */
        volatile boolean audio;
        private final RelayAudioFeed sound;
        private final java.util.function.Consumer<RelayAudio.Mono> tap = this::sound;
        private int frameId;

        Uploader(String name, int maxWidth, int fps, float quality, int budget) {
            this.name = name;
            this.sound = new RelayAudioFeed(name);
            configure(maxWidth, fps, quality, budget);
            Thread t = new Thread(this, "NDI-Relay-Upload-" + name);
            t.setDaemon(true);
            t.start();
            LOGGER.info("[ndidisplays] relay: uploading '{}' ({} px wide, {} fps)", name, this.maxWidth, this.fps);
        }

        void configure(int maxWidth, int fps, float quality, int budget) {
            this.maxWidth = Math.max(160, Math.min(3840, maxWidth));
            this.fps = Math.max(1, Math.min(60, fps));
            this.quality = quality;
            this.serverBudget = Math.max(0, budget);
        }

        /** On the NDI receiving thread. */
        private void sound(RelayAudio.Mono mono) {
            if (running && audio && Minecraft.getInstance().getConnection() != null
                    && !pacer.stalled(System.currentTimeMillis())) {
                sound.pass(mono, NetworkHandler.CHANNEL::sendToServer);
            }
        }

        private int budget() {
            int server = serverBudget;
            int link = linkBudget.get();
            return server > 0 ? Math.min(server, link) : link;
        }

        @Override
        public void run() {
            long lastSeq = -1L;
            long lastReport = System.currentTimeMillis();
            RelayEncoder encoder = new RelayEncoder();
            boolean warned = false;
            NdiStream tapped = null;
            while (running) {
                long start = System.currentTimeMillis();
                long interval = 1000L / fps;
                try {
                    if (start - lastReport >= REPORT_MS) {
                        lastReport = start;
                        RelayPacer.Report report = pacer.takeReport();
                        boolean used = report.offered() > 0 || report.inFlight() > 0;
                        linkBudget.update(start, report.congested() ? 1 : 0, used ? 1 : 0);
                    }
                    if (!running) {
                        break; // cleared on logout: do not recreate a receiver after shutdownAll
                    }
                    NdiStream stream = NdiManager.acquireLocal(name);
                    NdiStream wanted = audio ? stream : null;
                    if (tapped != null && tapped != wanted) {
                        tapped.untap(tap);
                    }
                    tapped = wanted;
                    if (tapped != null) {
                        tapped.tap(tap);
                    }
                    // Skip the encode too when the link would refuse the frame anyway.
                    if (stream != null && Minecraft.getInstance().getConnection() != null && pacer.wouldAdmit(start)) {
                        byte[][] jpeg = new byte[1][];
                        int width = maxWidth;
                        float q = quality;
                        int budget = budget();
                        lastSeq = stream.readNewest(lastSeq, (bgra, w, h, stride) ->
                                jpeg[0] = encoder.encode(bgra, w, h, stride, width, q, budget));
                        if (jpeg[0] != null) {
                            send(jpeg[0]);
                        }
                    }
                } catch (Throwable t) {
                    if (!warned) {
                        warned = true;
                        LOGGER.warn("[ndidisplays] relay upload of '{}' failed: {}", name, t.toString());
                    }
                }
                long wait = interval - (System.currentTimeMillis() - start);
                try {
                    Thread.sleep(Math.max(1L, wait));
                } catch (InterruptedException e) {
                    return;
                }
            }
        }

        private void send(byte[] jpeg) {
            int size = RelayChunkPacket.UPLOAD_CHUNK;
            int count = (jpeg.length + size - 1) / size;
            if (count == 0 || count > RelayChunkPacket.MAX_CHUNKS) {
                return;
            }
            int id = frameId++ & 0x3FFFFFFF;
            if (!pacer.admit(System.currentTimeMillis(), id, jpeg.length)) {
                return;
            }
            linkBudget.sent(jpeg.length);
            for (int i = 0; i < count && running; i++) {
                byte[] part = Arrays.copyOfRange(jpeg, i * size, Math.min(jpeg.length, (i + 1) * size));
                NetworkHandler.CHANNEL.sendToServer(new RelayChunkPacket(name, id, i, count, part));
            }
        }
    }

    // ---- viewer side (network thread) ------------------------------------------------------

    private static final class Assembly {
        final int frameId;
        final byte[][] parts;
        int received;

        Assembly(int frameId, int count) {
            this.frameId = frameId;
            this.parts = new byte[count][];
        }
    }

    private static final Map<String, Assembly> ASSEMBLIES = new ConcurrentHashMap<>();
    private static final Map<String, byte[]> PENDING = new ConcurrentHashMap<>();
    private static final Set<String> SCHEDULED = ConcurrentHashMap.newKeySet();
    /** Several, so one big source does not hold up the rest; one source is only ever on one of them. */
    private static final ExecutorService DECODER = Executors.newFixedThreadPool(
            Math.max(1, Math.min(4, Runtime.getRuntime().availableProcessors() / 4)), r -> {
        Thread t = new Thread(r, "NDI-Relay-Decode");
        t.setDaemon(true);
        return t;
    });

    public static void onChunk(RelayChunkPacket chunk) {
        byte[] whole;
        synchronized (ASSEMBLIES) {
            Assembly a = ASSEMBLIES.get(chunk.name());
            if (a == null || a.frameId != chunk.frameId() || a.parts.length != chunk.count()) {
                // A new frame supersedes any unfinished one: late is as good as lost.
                a = new Assembly(chunk.frameId(), chunk.count());
                ASSEMBLIES.put(chunk.name(), a);
            }
            if (a.parts[chunk.index()] == null) {
                a.parts[chunk.index()] = chunk.data();
                a.received++;
            }
            if (a.received < a.parts.length) {
                return;
            }
            ASSEMBLIES.remove(chunk.name());
            // Whole: tell the server at once, it paces the next frames to this link by it.
            NetworkHandler.CHANNEL.sendToServer(new RelayAckPacket(chunk.name(), chunk.frameId()));
            int total = 0;
            for (byte[] p : a.parts) {
                total += p.length;
            }
            whole = new byte[total];
            int off = 0;
            for (byte[] p : a.parts) {
                System.arraycopy(p, 0, whole, off, p.length);
                off += p.length;
            }
        }
        String name = chunk.name();
        // Latest wins: if the decoder is behind, the older frame is simply replaced.
        PENDING.put(name, whole);
        if (SCHEDULED.add(name)) {
            DECODER.execute(() -> decode(name));
        }
    }

    public static void onAudio(RelayAudioPacket sound) {
        float[] mono = RelayAudio.decode(sound.data());
        if (mono != null) {
            NdiManager.forEachRelayed(sound.name(), stream -> stream.pushAudio(mono, sound.rate()));
        }
    }

    private static boolean decodeWarned;

    /** Each decoder's last picture, to unpack the next into; a stream copies what it is given. */
    private static final ThreadLocal<byte[]> UNPACKED = new ThreadLocal<>();

    private static void decode(String name) {
        try {
            byte[] jpeg = PENDING.remove(name);
            if (jpeg != null) {
                decode(name, jpeg);
            }
        } finally {
            // Only now may another thread take this source, or its frames could land out of order.
            SCHEDULED.remove(name);
        }
        if (PENDING.containsKey(name) && SCHEDULED.add(name)) {
            DECODER.execute(() -> decode(name));
        }
    }

    private static void decode(String name, byte[] jpeg) {
        try {
            RelayCodec.Decoded frame = RelayCodec.decodeJpeg(jpeg, UNPACKED.get());
            if (frame == null) {
                return;
            }
            UNPACKED.set(frame.bgra());
            ByteBuffer pixels = ByteBuffer.wrap(frame.bgra());
            NdiManager.forEachRelayed(name, stream -> {
                pixels.rewind();
                stream.pushFrame(pixels, frame.width(), frame.height());
            });
        } catch (Throwable t) {
            if (!decodeWarned) {
                decodeWarned = true;
                LOGGER.warn("[ndidisplays] relay frame for '{}' could not be decoded: {}", name, t.toString());
            }
        }
    }
}
