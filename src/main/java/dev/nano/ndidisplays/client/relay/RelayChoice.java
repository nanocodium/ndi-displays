package dev.nano.ndidisplays.client.relay;

import com.mojang.logging.LogUtils;
import org.slf4j.Logger;

import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Decides, in AUTO relay mode, when a source this machine can see is still better taken from the
 * server.
 *
 * Seeing a source is not the same as being able to receive it. Over a VPN such as ZeroTier a source
 * on the far side of the internet is listed like one on the LAN, but NDI needs 100 Mbit/s and more,
 * so a wall got a picture now and then while the relay, made for exactly that line, stood by.
 *
 * So the pictures are counted. A source that brings less than half its own frame rate for two windows
 * is tried through the relay, and stays there only if that really is faster: a source that is slow by
 * itself goes back to direct reception, and is left alone for a while.
 *
 * No game classes, and the time is passed in, so the tests can run it without waiting.
 */
public final class RelayChoice {

    private static final Logger LOGGER = LogUtils.getLogger();

    static final long WINDOW_MS = 4_000;
    private static final int SLOW_WINDOWS = 2;
    /** The relay starts small and has to find a feeder first. */
    static final long TRIAL_GRACE_MS = 5_000;
    private static final long FIRST_RETRY_MS = 60_000;
    private static final long LAST_RETRY_MS = 16 * 60_000;

    private static final class State {
        volatile boolean relay;
        boolean confirmed;
        double directFps;
        long trialEnds;
        long retryAt;
        long retryDelay = FIRST_RETRY_MS;
        /** Which stream the count below belongs to. */
        long stream = Long.MIN_VALUE;
        long windowStart;
        long windowFrames;
        int slowWindows;

        void restart(long id, long now, long frames) {
            stream = id;
            windowStart = now;
            windowFrames = frames;
        }
    }

    private static final Map<String, State> STATES = new ConcurrentHashMap<>();

    private RelayChoice() {
    }

    /** Whether a wall asking for {@code name} is better off with the relay than with its own receiver. */
    public static boolean prefersRelay(String name) {
        State s = STATES.get(name);
        return s != null && s.relay;
    }

    /**
     * Once a second for a source received directly while the server offers it too.
     *
     * @param stream     tells one receiver from the next, whose count starts again
     * @param frames     pictures received so far
     * @param sourceFps  the frame rate the source says it has, 0 before the first picture
     */
    public static void direct(String name, long now, long stream, long frames, double sourceFps) {
        State s = STATES.computeIfAbsent(name, k -> new State());
        synchronized (s) {
            if (s.relay) {
                return;
            }
            if (s.stream != stream || frames < s.windowFrames) {
                s.restart(stream, now, frames);
                s.slowWindows = 0;
                return;
            }
            long passed = now - s.windowStart;
            if (passed < WINDOW_MS) {
                return;
            }
            double fps = (frames - s.windowFrames) * 1000.0 / passed;
            s.restart(stream, now, frames);
            boolean slow = sourceFps > 0 ? fps < sourceFps / 2 : fps == 0;
            s.slowWindows = slow ? s.slowWindows + 1 : 0;
            if (s.slowWindows >= SLOW_WINDOWS && now >= s.retryAt) {
                tryRelay(name, fps, now);
            }
        }
    }

    /** Moves a source to the relay, to see whether it beats {@code directFps}. */
    public static void tryRelay(String name, double directFps, long now) {
        State s = STATES.computeIfAbsent(name, k -> new State());
        synchronized (s) {
            s.relay = true;
            s.confirmed = false;
            s.directFps = directFps;
            s.slowWindows = 0;
            s.trialEnds = now + TRIAL_GRACE_MS + WINDOW_MS;
            s.stream = Long.MIN_VALUE;
        }
        LOGGER.info("[ndidisplays] NDI source '{}' only reaches this machine at {} fps; trying the server relay",
                name, String.format(Locale.ROOT, "%.1f", directFps));
    }

    /** Once a second for a source drawn from the relay because of this class. */
    public static void relayed(String name, long now, long stream, long frames) {
        State s = STATES.get(name);
        if (s == null) {
            return;
        }
        synchronized (s) {
            if (!s.relay || s.confirmed) {
                return;
            }
            if (s.stream != stream || frames < s.windowFrames || now < s.trialEnds - WINDOW_MS) {
                s.restart(stream, now, frames);
                s.trialEnds = Math.max(s.trialEnds, now + WINDOW_MS);
                return;
            }
            if (now < s.trialEnds) {
                return;
            }
            double fps = (frames - s.windowFrames) * 1000.0 / Math.max(1, now - s.windowStart);
            if (fps > Math.max(s.directFps * 1.5, s.directFps + 1)) {
                s.confirmed = true;
                s.retryDelay = FIRST_RETRY_MS;
                LOGGER.info("[ndidisplays] NDI source '{}' stays on the server relay: {} fps", name,
                        String.format(Locale.ROOT, "%.1f", fps));
            } else {
                s.relay = false;
                s.stream = Long.MIN_VALUE;
                s.slowWindows = 0;
                s.retryAt = now + s.retryDelay;
                s.retryDelay = Math.min(LAST_RETRY_MS, s.retryDelay * 2);
                LOGGER.info("[ndidisplays] NDI source '{}' is no faster over the server relay ({} fps); back to direct",
                        name, String.format(Locale.ROOT, "%.1f", fps));
            }
        }
    }

    /** Another server: another way to every source. */
    public static void clear() {
        STATES.clear();
    }
}
