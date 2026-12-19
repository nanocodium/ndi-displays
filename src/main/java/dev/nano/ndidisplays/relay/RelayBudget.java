package dev.nano.ndidisplays.relay;

/**
 * How big one relayed frame may be, in bytes, so that the links carrying the stream keep up.
 *
 * Fed with {@link RelayPacer.Report}s about twice a second. When enough links are congested the
 * budget shrinks by a quarter; after two calm seconds it grows by a tenth each second, but never
 * far past the frames actually being sent, so a sudden congestion is answered at once instead of
 * first walking down from an unused ceiling. The encoder ({@link RelayEncoder}) lowers JPEG
 * quality, then resolution, to meet it.
 *
 * Plain Java with no game classes.
 */
public final class RelayBudget {

    /** Smallest frame we shrink to: about 320 pixels wide at low quality. */
    public static final int MIN = 8_000;
    /** Ceiling; the configured width and quality usually stop well below it. */
    public static final int MAX = 600_000;
    /** First guess: a 960-wide frame at the default quality, for typical video. */
    public static final int START = 110_000;

    static final long CALM_BEFORE_GROWTH_MS = 2_000;
    static final long GROWTH_INTERVAL_MS = 1_000;

    private int budget = START;
    private long calmSince = -1;
    private long lastGrowth;
    /** Recent frame size, smoothed. */
    private double recentBytes;

    /** Bytes per frame the stream should aim at. */
    public synchronized int get() {
        return budget;
    }

    /** A frame of this size went out on the stream. */
    public synchronized void sent(int bytes) {
        if (bytes <= 0) {
            return;
        }
        recentBytes = recentBytes <= 0 ? bytes : recentBytes * 0.8 + bytes * 0.2;
    }

    /**
     * One round of reports.
     *
     * @param congested links that could not keep up since the last round
     * @param links     links that carried the stream
     * @return the budget after this round
     */
    public synchronized int update(long now, int congested, int links) {
        if (calmSince < 0) {
            calmSince = now;
        }
        if (links <= 0) {
            return budget;
        }
        // One bad link in a small group pulls everyone down (it is usually the host's upload);
        // in a big crowd a single slow player only loses frames, not everyone's picture.
        int need = Math.max(1, links / 4);
        if (congested >= need) {
            int base = recentBytes > 0 ? (int) Math.min(budget, recentBytes) : budget;
            budget = Math.max(MIN, base * 3 / 4);
            calmSince = now;
            return budget;
        }
        if (now - calmSince >= CALM_BEFORE_GROWTH_MS && now - lastGrowth >= GROWTH_INTERVAL_MS) {
            lastGrowth = now;
            int cap = recentBytes > 0 ? (int) Math.max(budget, recentBytes * 1.5) : MAX;
            budget = Math.min(MAX, Math.min(cap, Math.max(budget + 1_000, budget * 11 / 10)));
        }
        return budget;
    }
}
