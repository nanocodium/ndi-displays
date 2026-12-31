package dev.nano.ndidisplays.client.ndi;

import com.mojang.logging.LogUtils;
import dev.nano.ndidisplays.NdiRuntime;
import me.walkerknapp.devolay.Devolay;
import me.walkerknapp.devolay.DevolayFinder;
import me.walkerknapp.devolay.DevolayReceiver;
import me.walkerknapp.devolay.DevolayRouter;
import me.walkerknapp.devolay.DevolaySource;
import org.slf4j.Logger;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Client-side NDI runtime: initialises the NDI library, discovers sources on the
 * network, and owns one {@link NdiStream} per requested source name. Streams that
 * no wall has rendered for a while are shut down automatically.
 *
 * Reception is per-client on purpose — every viewer pulls the stream themselves,
 * exactly like every media server / processor on a real stage network would.
 */
public final class NdiManager {

    private static final Logger LOGGER = LogUtils.getLogger();
    private static final long STREAM_IDLE_TIMEOUT_MS = 15_000;

    private static volatile boolean initAttempted;
    private static volatile boolean available;
    private static volatile String status = "NDI not initialised";
    private static volatile List<String> sourceNames = List.of();

    private static DevolayFinder finder;
    private static Thread finderThread;
    private static volatile boolean exiting;
    private static final Map<String, NdiStream> streams = new ConcurrentHashMap<>();
    /** Map-key prefix for receivers the relay uploader forces local, beside the walls' own. */
    private static final String LOCAL_KEY = "\u0000local\u0000";
    /** Set once the finder has had time to see the LAN, so AUTO relay does not fire at startup. */
    private static volatile long discoveryReadyAt = Long.MAX_VALUE;
    private static long lastRelayCheck;

    /** How often the source list is read. NDI keeps it current by itself on its own threads. */
    private static final int FIND_INTERVAL_MS = 1_000;

    /**
     * Serialises every call into the {@link DevolayFinder}, and guards the lifetime of the
     * {@link DevolaySource} handles it hands out.
     *
     * Two separate hazards need this one lock:
     *
     * 1. A single NDI find instance is not safe for concurrent calls, and it is read from the
     *    finder thread, every receive thread and the game thread.
     *
     * 2. {@code getCurrentSources()} calls {@code close()} — and therefore
     *    {@code deallocSource()} — on every handle it returned the previous time, so a
     *    source is only valid between one call and the next. Retaining those handles is a
     *    native use-after-free: {@code new DevolayReceiver(source, …)} reads
     *    {@code structPointer} directly with no closed check, so it would build a receiver
     *    from freed memory.
     *
     * So every read of a DevolaySource happens under this lock, and receivers are
     * constructed before it is released — a receiver copies the source's connection
     * details, so it stays valid once created.
     */
    private static final Object SOURCE_LOCK = new Object();

    private NdiManager() {
    }

    public static synchronized void ensureInit() {
        if (initAttempted) {
            return;
        }
        initAttempted = true;
        try {
            NdiRuntime.load();
            finder = new DevolayFinder();
            available = true;
            status = "NDI runtime loaded";
            finderThread = new Thread(NdiManager::runFinderLoop, "NDI-Finder");
            finderThread.setDaemon(true);
            finderThread.start();
            if (net.minecraft.Util.getPlatform() != net.minecraft.Util.OS.WINDOWS) {
                Runtime.getRuntime().addShutdownHook(new Thread(NdiManager::closeForExit, "NDI-Exit"));
            }
            discoveryReadyAt = System.currentTimeMillis() + 3_000;
            LOGGER.info("[ndidisplays] NDI runtime initialised: {}", ndiVersion());
        } catch (Throwable t) {
            available = false;
            status = "NDI runtime not found — install the NDI runtime (ndi.video/tools)";
            LOGGER.warn("[ndidisplays] Could not initialise NDI: {}", NdiRuntime.reason(t));
        }
    }

    /**
     * Shutdown hook: takes the runtime down before the process's own teardown does it underneath
     * NDI's threads (see {@link NdiStream#closeForExit}). A hook rather than a game event, because by
     * now the render thread has stopped for good and nothing can open a new stream behind our back.
     * The work is on a daemon thread so that a runtime that hangs cannot keep the game from closing.
     */
    private static void closeForExit() {
        exiting = true;
        available = false;
        Thread worker = new Thread(() -> {
            finderThread.interrupt();
            if (!NdiStream.closeForExit()) {
                return;
            }
            try {
                finderThread.join(2000);
            } catch (InterruptedException e) {
                return;
            }
            if (!finderThread.isAlive()) {
                finder.close();
            }
        }, "NDI-Exit-Worker");
        worker.setDaemon(true);
        worker.start();
        try {
            worker.join(6000);
        } catch (InterruptedException ignored) {
            // the JVM is going down either way
        }
        leaveBeforeNativeTeardown();
    }

    /**
     * libndi keeps worker threads of its own after every stream, receiver and finder is closed, and
     * its teardown frees what they are still using: the game, already saved and shut down, then ends
     * in a segfault that launchers report as a crash. C runs exit handlers last-registered first, so
     * this one, registered now, ends the process with its own exit code before libndi's turn comes.
     * glibc only; anywhere else the lookup fails and the process exits as it always did.
     */
    private static void leaveBeforeNativeTeardown() {
        if (net.minecraft.Util.getPlatform() != net.minecraft.Util.OS.LINUX) {
            return;
        }
        try {
            com.sun.jna.NativeLibrary libc = com.sun.jna.NativeLibrary.getInstance("c");
            libc.getFunction("on_exit").invokeInt(new Object[]{
                    libc.getFunction("_exit"), com.sun.jna.Pointer.NULL});
        } catch (Throwable t) {
            LOGGER.debug("[ndidisplays] no exit handler: {}", t.toString());
        }
    }

    private static void runFinderLoop() {
        while (!exiting) {
            try {
                // Only the names escape this block — they are copied into Java strings
                // while the handles are still alive.
                List<String> names;
                Thread.sleep(FIND_INTERVAL_MS);
                synchronized (SOURCE_LOCK) {
                    // Never waitForSources() in here: the game thread takes this lock to patch a
                    // router, and used to stand still for as long as that call waited.
                    DevolaySource[] found = finder.getCurrentSources();
                    names = new ArrayList<>(found.length);
                    for (DevolaySource src : found) {
                        names.add(src.getSourceName());
                    }
                }
                sourceNames = List.copyOf(names);
            } catch (InterruptedException e) {
                return;
            } catch (Throwable t) {
                LOGGER.warn("[ndidisplays] NDI finder error: {}", t.toString());
                try {
                    Thread.sleep(5000);
                } catch (InterruptedException e) {
                    return;
                }
            }
        }
    }

    /** The loaded NDI runtime's own version string, for diagnosing runtime/binding mismatches. */
    private static String ndiVersion() {
        try {
            return Devolay.getNDIVersion();
        } catch (Throwable t) {
            return "version unavailable";
        }
    }

    public static boolean isAvailable() {
        ensureInit();
        return available;
    }

    public static String getStatus() {
        ensureInit();
        if (!available && dev.nano.ndidisplays.client.relay.RelayClient.isActive()) {
            return "No local NDI runtime — walls use the server relay";
        }
        return status;
    }

    /**
     * Names of every source a wall can show: those visible on this machine's network, plus
     * those the Minecraft server can relay.
     */
    public static List<String> getSourceNames() {
        ensureInit();
        List<String> relayed = dev.nano.ndidisplays.client.relay.RelayClient.catalog();
        if (relayed.isEmpty()) {
            return sourceNames;
        }
        java.util.LinkedHashSet<String> all = new java.util.LinkedHashSet<>(sourceNames);
        all.addAll(relayed);
        return List.copyOf(all);
    }

    /** Names of the NDI sources visible on this machine's own network only. */
    public static List<String> getLocalSourceNames() {
        ensureInit();
        return sourceNames;
    }

    /** Whether the local finder has had a few seconds to discover the LAN. */
    public static boolean localDiscoveryReady() {
        return System.currentTimeMillis() >= discoveryReadyAt;
    }

    /** Whether a local source matches {@code name} by the same rule receivers connect with. */
    public static boolean hasLocalSource(String name) {
        if (name == null || name.isBlank() || !isAvailable()) {
            return false;
        }
        return match(sourceNames, NdiNames.safe(name)) >= 0;
    }

    /**
     * Points an existing receiver at the source matching {@code name}. Exact match first,
     * then a case-insensitive substring match so "OBS" finds "STAGE-PC (OBS)".
     *
     * The receiver is retargeted with {@code connect()} rather than recreated: every JVM
     * crash observed on NDI 6 has been inside {@code NDIlib_recv_destroy}, so receivers
     * are built once per stream and live until the stream ends. The source handle is only
     * touched inside {@link #SOURCE_LOCK}, because the finder frees the previous poll's
     * handles on every new poll.
     *
     * @return false when NDI is unavailable or no source currently matches
     */
    static boolean connectReceiver(DevolayReceiver receiver, String name) {
        if (name == null || name.isBlank() || !isAvailable()) {
            return false;
        }
        String wanted = NdiNames.safe(name);
        if (wanted.isBlank()) {
            return false;
        }
        synchronized (SOURCE_LOCK) {
            DevolaySource match = find(wanted);
            if (match == null) {
                return false;
            }
            receiver.connect(match);
            return true;
        }
    }

    /**
     * The source called {@code wanted}: its full name, else the sender's own name after the machine's,
     * else whatever contains it. Without the middle step the camera at 1,-60,1 could find the one at
     * 1,-60,10. Only inside {@link #SOURCE_LOCK}.
     */
    private static DevolaySource find(String wanted) {
        DevolaySource[] found = finder.getCurrentSources();
        List<String> names = new ArrayList<>(found.length);
        for (DevolaySource src : found) {
            names.add(src.getSourceName());
        }
        int at = match(names, wanted);
        return at < 0 ? null : found[at];
    }

    /**
     * Which of {@code names} a screen asking for {@code wanted} means, or -1: the exact name,
     * else the sender of that name on any machine, else the first that contains it.
     */
    public static int match(List<String> names, String wanted) {
        if (wanted.isBlank()) {
            return -1;
        }
        String needle = wanted.toLowerCase(Locale.ROOT);
        int sender = -1;
        int part = -1;
        for (int i = 0; i < names.size(); i++) {
            String name = names.get(i);
            if (name.equals(wanted)) {
                return i;
            }
            if (sender < 0 && name.endsWith(" (" + wanted + ")")) {
                sender = i;
            }
            if (part < 0 && name.toLowerCase(Locale.ROOT).contains(needle)) {
                part = i;
            }
        }
        return sender >= 0 ? sender : part;
    }

    /**
     * Points a router at the source matching {@code name}, or clears it when nothing
     * matches. Same handle-lifetime rule as {@link #connectReceiver}: the DevolaySource is
     * only touched inside {@link #SOURCE_LOCK}, because the finder frees the previous
     * poll's handles on every new poll.
     *
     * @return true when the router is now pointed at a live source
     */
    public static boolean routeTo(DevolayRouter router, String name) {
        if (router == null || !isAvailable()) {
            return false;
        }
        if (name == null || name.isBlank()) {
            router.clearSource();
            return false;
        }
        String wanted = NdiNames.safe(name);
        if (wanted.isBlank()) {
            return false;
        }
        synchronized (SOURCE_LOCK) {
            DevolaySource match = find(wanted);
            if (match == null) {
                router.clearSource();
                return false;
            }
            router.setSource(match);
            return true;
        }
    }

    /**
     * Called from renderers; returns null when no name is set, or when the source can come
     * neither from local NDI nor from the server relay.
     *
     * A source this machine cannot receive itself is drawn from the Minecraft server's relay
     * when the server offers it, which works with no NDI runtime installed at all.
     */
    public static NdiStream acquire(String sourceName) {
        if (sourceName == null || sourceName.isBlank()) {
            return null;
        }
        NdiStream stream = streams.get(sourceName);
        if (stream == null) {
            String relay = dev.nano.ndidisplays.client.relay.RelayClient.relayNameFor(sourceName);
            if (relay != null) {
                stream = streams.computeIfAbsent(sourceName, n -> NdiStream.relayed(n, relay));
            } else if (isAvailable()) {
                // The relay uploader may already hold a local receiver for this source: adopt it
                // instead of pulling the same stream off the LAN twice.
                NdiStream uploading = streams.remove(LOCAL_KEY + sourceName);
                if (uploading != null) {
                    NdiStream prior = streams.putIfAbsent(sourceName, uploading);
                    if (prior != null) {
                        streams.putIfAbsent(LOCAL_KEY + sourceName, uploading); // put it back
                        stream = prior;
                    } else {
                        stream = uploading;
                    }
                } else {
                    stream = streams.computeIfAbsent(sourceName, NdiStream::new);
                }
            } else {
                return null;
            }
        }
        stream.touch();
        return stream;
    }

    /** A local receiver regardless of relay settings, for uploading this source to the relay. */
    public static NdiStream acquireLocal(String sourceName) {
        if (sourceName == null || sourceName.isBlank() || !isAvailable()) {
            return null;
        }
        // A wall on this machine already receiving the source locally: share its receiver
        // rather than pulling the same stream off the LAN twice.
        NdiStream stream = streams.get(sourceName);
        if (stream == null || stream.isRelayed()) {
            stream = streams.computeIfAbsent(LOCAL_KEY + sourceName, k -> new NdiStream(sourceName));
        }
        stream.touch();
        return stream;
    }

    /** Relay source names that walls on this client are drawing. */
    public static java.util.Set<String> relayedNames() {
        java.util.Set<String> names = new java.util.HashSet<>();
        for (NdiStream stream : streams.values()) {
            if (stream.isRelayed()) {
                names.add(stream.getRelayName());
            }
        }
        return names;
    }

    /** Those of them somebody here wants to hear. */
    public static java.util.Set<String> relayedNamesHeard() {
        java.util.Set<String> names = new java.util.HashSet<>();
        for (NdiStream stream : streams.values()) {
            if (stream.isRelayed() && stream.isListenedTo()) {
                names.add(stream.getRelayName());
            }
        }
        return names;
    }

    /** Every relayed stream fed by relay source {@code relayName}. */
    public static void forEachRelayed(String relayName, java.util.function.Consumer<NdiStream> action) {
        for (NdiStream stream : streams.values()) {
            if (stream.isRelayed() && relayName.equals(stream.getRelayName())) {
                action.accept(stream);
            }
        }
    }

    /** Client tick: shut down streams nothing has rendered recently. */
    public static void tick() {
        dev.nano.ndidisplays.client.relay.RelayClient.tick();
        if (streams.isEmpty()) {
            return;
        }
        long now = System.currentTimeMillis();
        if (now - lastRelayCheck > 1_000) {
            lastRelayCheck = now;
            switchSources(now);
        }
        streams.entrySet().removeIf(e -> {
            if (now - e.getValue().getLastUsed() > STREAM_IDLE_TIMEOUT_MS) {
                e.getValue().shutdown();
                return true;
            }
            return false;
        });
    }

    /**
     * Moves a wall between local reception and the relay when that choice changes: the server
     * starts or stops offering a source, the LAN gains or loses it, or the mode is changed.
     * The stream is only dropped here; the next render re-acquires it from the right place.
     */
    private static void switchSources(long now) {
        streams.entrySet().removeIf(e -> {
            if (e.getKey().startsWith(LOCAL_KEY)) {
                return false;
            }
            NdiStream stream = e.getValue();
            dev.nano.ndidisplays.client.relay.RelayClient.watch(e.getKey(), stream, now);
            String relay = dev.nano.ndidisplays.client.relay.RelayClient.relayNameFor(e.getKey());
            boolean drop;
            if (stream.isRelayed()) {
                drop = !java.util.Objects.equals(relay, stream.getRelayName());
            } else {
                // In AUTO a local receiver moves when the network does not have its source, or
                // cannot bring it fast enough (RelayChoice); relayNameFor is null otherwise.
                drop = relay != null && now - stream.getCreatedAt() > 3_000;
            }
            if (drop) {
                stream.shutdown();
            }
            return drop;
        });
    }

    public static void shutdownAll() {
        streams.values().forEach(NdiStream::shutdown);
        streams.clear();
    }
}
