package dev.nano.ndidisplays.testkit;

import dev.nano.ndidisplays.relay.RelayBudget;
import dev.nano.ndidisplays.relay.RelayPacer;

import java.util.ArrayDeque;

/**
 * A relayed stream over one modelled link, on a pretend clock: no sockets, no waiting, same
 * answer every run. The link sends at a fixed rate through a queue and takes {@code rtt} for the
 * round trip; the encoder is assumed to meet the frame budget, up to what the source gives at
 * full quality. Checks the pacing and the budget together.
 */
final class RelayLinkModel {

    record Result(double fps, long worstDelayMs, long medianDelayMs, int lastBudget) {
    }

    private record Frame(int id, int bytes, long sentAt) {
    }

    private RelayLinkModel() {
    }

    /**
     * @param bytesPerSecond link rate
     * @param rttMs          round trip, split evenly both ways
     * @param fullFrameBytes frame size at the configured width and quality
     */
    static Result run(double bytesPerSecond, long rttMs, int fullFrameBytes, int seconds) {
        RelayPacer pacer = new RelayPacer();
        RelayBudget budget = new RelayBudget();
        ArrayDeque<Frame> queue = new ArrayDeque<>(); // waiting for or on the wire
        ArrayDeque<long[]> acks = new ArrayDeque<>(); // {arrivesAt, frameId}
        java.util.List<Long> delays = new java.util.ArrayList<>();
        double sentOfHead = 0;
        int delivered = 0;
        int nextId = 0;
        long end = seconds * 1000L;
        long warm = 5000;
        for (long now = 0; now < end; now++) {
            // the wire: bytesPerSecond / 1000 bytes leave the queue each millisecond
            double room = bytesPerSecond / 1000.0;
            while (room > 0 && !queue.isEmpty()) {
                Frame head = queue.peekFirst();
                double left = head.bytes - sentOfHead;
                if (left <= room) {
                    room -= left;
                    sentOfHead = 0;
                    queue.pollFirst();
                    long arrives = now + rttMs / 2;
                    if (now >= warm) {
                        delivered++;
                        delays.add(arrives - head.sentAt);
                    }
                    acks.addLast(new long[]{arrives + rttMs / 2, head.id});
                } else {
                    sentOfHead += room;
                    room = 0;
                }
            }
            while (!acks.isEmpty() && acks.peekFirst()[0] <= now) {
                pacer.ack(now, (int) acks.pollFirst()[1]);
            }
            if (now % 33 == 0) { // a 30 fps source
                int bytes = Math.max(RelayBudget.MIN, Math.min(fullFrameBytes, budget.get()));
                int id = nextId++;
                if (pacer.admit(now, id, bytes)) {
                    budget.sent(bytes);
                    queue.addLast(new Frame(id, bytes, now));
                }
            }
            if (now % 500 == 0) {
                RelayPacer.Report r = pacer.takeReport();
                budget.update(now, r.congested() ? 1 : 0, r.offered() > 0 || r.inFlight() > 0 ? 1 : 0);
            }
        }
        long[] sorted = delays.stream().mapToLong(Long::longValue).sorted().toArray();
        return new Result(delivered * 1000.0 / (end - warm),
                sorted.length == 0 ? -1 : sorted[sorted.length - 1],
                sorted.length == 0 ? -1 : sorted[sorted.length / 2], budget.get());
    }
}
