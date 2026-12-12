package dev.nano.ndidisplays.client.ndi;

import com.mojang.logging.LogUtils;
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

    /** Kept short so a blocking discovery wait cannot stall receiver creation for long. */
    private static final int FIND_WAIT_MS = 500;

    /**
     * Serialises every call into the {@link DevolayFinder}, and guards the lifetime of the
     * {@link DevolaySource} handles it hands out.
     *
     * Two separate hazards need this one lock:
     *
     * 1. Devolay marks {@code getCurrentSources()} synchronized but leaves
     *    {@code waitForSources()} unsynchronized, so without an external lock
     *    {@code NDIlib_find_wait_for_sources} can run on the finder thread while
     *    {@code NDIlib_find_get_current_sources} runs on a receive thread. A single NDI
     *    find instance is not safe for concurrent calls, and the latter also frees the
     *    previous source array while the former may be mutating the same list.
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
            Devolay.loadLibraries();
            finder = new DevolayFinder();
            available = true;
            status = "NDI runtime loaded";
            finderThread = new Thread(NdiManager::runFinderLoop, "NDI-Finder");
            finderThread.setDaemon(true);
            finderThread.start();
            if (net.minecraft.Util.getPlatform() != net.minecraft.Util.OS.WINDOWS) {
                Runtime.getRuntime().addShutdownHook(new Thread(NdiManager::closeForExit, "NDI-Exit"));
            }
            LOGGER.info("[ndidisplays] NDI runtime initialised: {}", ndiVersion());
        } catch (Throwable t) {
            available = false;
            status = "NDI runtime not found — install the NDI runtime (ndi.video/tools)";
            LOGGER.warn("[ndidisplays] Could not initialise NDI: {}", t.toString());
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
                synchronized (SOURCE_LOCK) {
                    finder.waitForSources(FIND_WAIT_MS);
                    DevolaySource[] found = finder.getCurrentSources();
                    names = new ArrayList<>(found.length);
                    for (DevolaySource src : found) {
                        names.add(src.getSourceName());
                    }
                }
                sourceNames = List.copyOf(names);
                Thread.sleep(1000);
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
        return status;
    }

    /** Names of all NDI sources currently visible on the network. */
    public static List<String> getSourceNames() {
        ensureInit();
        return sourceNames;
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
        String needle = wanted.toLowerCase(Locale.ROOT);
        DevolaySource sender = null;
        DevolaySource part = null;
        for (DevolaySource src : finder.getCurrentSources()) {
            String name = src.getSourceName();
            if (name.equals(wanted)) {
                return src;
            }
            if (sender == null && name.endsWith(" (" + wanted + ")")) {
                sender = src;
            }
            if (part == null && name.toLowerCase(Locale.ROOT).contains(needle)) {
                part = src;
            }
        }
        return sender != null ? sender : part;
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

    /** Called from renderers; returns null when NDI is unavailable or no name is set. */
    public static NdiStream acquire(String sourceName) {
        if (sourceName == null || sourceName.isBlank() || !isAvailable()) {
            return null;
        }
        NdiStream stream = streams.computeIfAbsent(sourceName, NdiStream::new);
        stream.touch();
        return stream;
    }

    /** Client tick: shut down streams nothing has rendered recently. */
    public static void tick() {
        if (streams.isEmpty()) {
            return;
        }
        long now = System.currentTimeMillis();
        streams.entrySet().removeIf(e -> {
            if (now - e.getValue().getLastUsed() > STREAM_IDLE_TIMEOUT_MS) {
                e.getValue().shutdown();
                return true;
            }
            return false;
        });
    }

    public static void shutdownAll() {
        streams.values().forEach(NdiStream::shutdown);
        streams.clear();
    }
}
