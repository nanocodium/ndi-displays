package dev.nano.ndidisplays.relay;

import java.util.ArrayDeque;

/**
 * Paces relayed frames over one link (server to a viewer, or an uploading player to the server)
 * from the far end's acknowledgements.
 *
 * The relay used to send a frame whenever Netty called the connection writable. Netty's limit is
 * 64 KB, smaller than one frame, and the operating system buffers megabytes more behind it, so on
 * a link slower than the stream the sender either stalled after every frame or filled the line
 * with seconds of old video, and the player's own game packets queued behind it.
 *
 * Here every frame is acknowledged by the receiver once it is whole. A link that has frames out
 * for no longer than its own round trip plus {@link #TARGET_QUEUE_MS} takes the next one; one
 * with a queue longer than that skips it. Several frames may be out at once, so a long round trip
 * does not cap the frame rate. Skips are counted, and {@link RelayBudget} turns them into a
 * smaller frame for the stream, so the frame rate comes back at a lower quality instead of
 * staying at one picture now and then.
 *
 * Plain Java with no game classes, so it runs on a dedicated server and in tests alike.
 */
public final class RelayPacer {

    /** Queueing delay above the link's own round trip that we accept before skipping frames. */
    static final long TARGET_QUEUE_MS = 90;
    /** Frames out at once. Enough for 30 fps over a 500 ms round trip. */
    static final int MAX_IN_FLIGHT = 16;
    /** Bytes out at once, whatever the round trip. */
    static final long MAX_BYTES_IN_FLIGHT = 4L << 20;
    /** Frames out at once before the first acknowledgement. */
    static final int START_IN_FLIGHT = 2;
    /** Round trip assumed until the first acknowledgement arrives. */
    static final long DEFAULT_BASELINE_MS = 250;
    /** A frame unacknowledged this long means the far end stopped reading. */
    static final long STALL_MS = 3_000;
    /** While stalled, one frame goes out this often, to notice when it reads again. */
    static final long PROBE_MS = 1_000;
    /** The round trip is the smallest delay seen over the last one or two of these windows. */
    static final long BASELINE_WINDOW_MS = 10_000;

    private record Sent(int frameId, long at, int bytes) {
    }

    /** Snapshot of what happened since the last {@link #takeReport}. */
    public record Report(int offered, int skipped, long worstQueueMs, int inFlight) {

        /** True when this link could not keep up with the stream as it is. */
        public boolean congested() {
            if (worstQueueMs > TARGET_QUEUE_MS) {
                return true;
            }
            return offered >= 3 && skipped * 100 > offered * 15;
        }
    }

    private final ArrayDeque<Sent> inFlight = new ArrayDeque<>();
    private long bytesInFlight;
    private long windowMin = Long.MAX_VALUE;
    private long previousWindowMin = Long.MAX_VALUE;
    private long windowStart = -1;
    private long lastProbe;
    /**
     * Set when a queue forms: nothing more goes out until every frame out has come back. A queue
     * that is only trimmed hovers at the limit, and the round trip measured under it creeps up,
     * which raises the limit in turn; drained, the next frame measures the true round trip.
     */
    private boolean draining;
    private int offered;
    private int skipped;
    private long worstQueue;

    /** Round trip plus the transfer time of one frame, as measured. */
    public synchronized long baselineMs() {
        long min = Math.min(windowMin, previousWindowMin);
        return min == Long.MAX_VALUE ? DEFAULT_BASELINE_MS : min;
    }

    /**
     * Whether a frame offered now should go out on this link. A true answer records the frame as
     * out; the caller must then send it whole.
     */
    public synchronized boolean admit(long now, int frameId, int bytes) {
        offered++;
        if (canSend(now, bytes, true)) {
            inFlight.addLast(new Sent(frameId, now, Math.max(0, bytes)));
            bytesInFlight += Math.max(0, bytes);
            return true;
        }
        skipped++;
        return false;
    }

    /** Whether a frame offered now would go out, without recording anything. */
    /** Nothing has come back for a long time: whatever else is sent only piles up. */
    public synchronized boolean stalled(long now) {
        Sent oldest = inFlight.peekFirst();
        return oldest != null && now - oldest.at > STALL_MS;
    }

    public synchronized boolean wouldAdmit(long now) {
        return canSend(now, 0, false);
    }

    private boolean canSend(long now, int bytes, boolean commit) {
        Sent oldest = inFlight.peekFirst();
        if (oldest == null) {
            if (commit) {
                draining = false;
            }
            return true;
        }
        long age = now - oldest.at;
        if (age > STALL_MS) {
            // Nothing has come back for a long time: the far end is not reading. Probe now and
            // then instead of piling frames into its socket.
            if (now - lastProbe < PROBE_MS) {
                return false;
            }
            if (commit) {
                lastProbe = now;
            }
            return true;
        }
        if (draining || inFlight.size() >= MAX_IN_FLIGHT || bytesInFlight + bytes > MAX_BYTES_IN_FLIGHT) {
            return false;
        }
        if (windowMin == Long.MAX_VALUE && previousWindowMin == Long.MAX_VALUE && inFlight.size() >= START_IN_FLIGHT) {
            return false; // nothing measured yet: do not pour a second of video into an unknown link
        }
        long queue = age - baselineMs();
        if (queue <= TARGET_QUEUE_MS) {
            return true;
        }
        if (commit) {
            draining = true;
            if (queue > worstQueue) {
                worstQueue = queue;
            }
        }
        return false;
    }

    /** The far end has frame {@code frameId} whole. Frames sent before it count as done too. */
    public synchronized void ack(long now, int frameId) {
        boolean known = false;
        for (Sent s : inFlight) {
            if (s.frameId == frameId) {
                known = true;
                break;
            }
        }
        if (!known) {
            return;
        }
        Sent s;
        do {
            s = inFlight.pollFirst();
            bytesInFlight -= s.bytes;
        } while (s.frameId != frameId);
        long delay = Math.max(0, now - s.at);
        if (windowStart < 0) {
            windowStart = now;
        } else if (now - windowStart >= BASELINE_WINDOW_MS) {
            previousWindowMin = windowMin;
            windowMin = Long.MAX_VALUE;
            windowStart = now;
        }
        if (delay < windowMin) {
            windowMin = delay;
        }
        long queue = delay - baselineMs();
        if (queue > worstQueue) {
            worstQueue = queue;
        }
    }

    /** What happened since the last call, for {@link RelayBudget}. */
    public synchronized Report takeReport() {
        Report r = new Report(offered, skipped, worstQueue, inFlight.size());
        offered = 0;
        skipped = 0;
        worstQueue = 0;
        return r;
    }
}
