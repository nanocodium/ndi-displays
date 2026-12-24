package dev.nano.ndidisplays.client.ndi;

/**
 * The last moments of sound of one NDI source, mixed down to one channel. The receiver writes, any
 * number of {@link Reader}s follow at their own place.
 */
public final class NdiAudio {

    /** What readers get, whatever the source sends. */
    public static final int OUT_RATE = 48_000;
    private static final int SIZE = 1 << 17;
    /** How far a reader keeps behind the source: enough for a late packet and an uneven game tick. */
    private final double behindSeconds;
    private static final double MOST_BEHIND = 0.5;

    private final float[] ring = new float[SIZE];
    private long written;
    private int rate = OUT_RATE;
    private volatile long lastAt;

    /** @param relayed whether it comes over the Minecraft connection, which is less even than a local network */
    NdiAudio(boolean relayed) {
        behindSeconds = relayed ? 0.2 : 0.085;
    }

    synchronized void write(float[] mono, int from) {
        if (from != rate) {
            rate = from;
            written += SIZE; // readers start again behind it
            java.util.Arrays.fill(ring, 0.0F);
        }
        for (float s : mono) {
            ring[(int) (written++ & SIZE - 1)] = s;
        }
        lastAt = System.currentTimeMillis();
    }

    /** Whether the source has sent sound, silent or not, in the last {@code ms}. */
    public boolean heard(long ms) {
        return System.currentTimeMillis() - lastAt < ms;
    }

    public final class Reader {
        private double at = -1.0;
        private boolean started;
        private double level = -1.0;
        private float gain;

        /**
         * Fills {@code out} with the next samples, or with silence while there are none. The source's clock
         * and the sound card's never quite agree, so it plays a hair faster or slower to stay in place.
         */
        public void read(float[] out) {
            synchronized (NdiAudio.this) {
                double behind = behindSeconds * rate;
                double step = rate / (double) OUT_RATE;
                if (at < 0) {
                    at = Math.max(0, written - behind);
                }
                if (!started) {
                    if (written - at < behind) {
                        java.util.Arrays.fill(out, 0.0F);
                        return;
                    }
                    started = true;
                    level = -1.0;
                    gain = 0.0F;
                }
                if (written - at > MOST_BEHIND * rate) { // after a pause, or a new sample rate
                    at = written - behind;
                    level = -1.0;
                    gain = 0.0F;
                }
                double ready = written - at;
                level = level < 0 ? ready : level + (ready - level) * 0.05;
                step *= 1.0 + Math.max(-0.004, Math.min(0.004, (level - behind) / behind * 0.01));
                for (int i = 0; i < out.length; i++) {
                    if (at + 1 >= written) { // ran dry: silence, and a fresh start further back
                        java.util.Arrays.fill(out, i, out.length, 0.0F);
                        for (int k = Math.max(0, i - 200); k < i; k++) {
                            out[k] *= (i - k) / 200.0F;
                        }
                        started = false;
                        at = written;
                        return;
                    }
                    long whole = (long) at;
                    float part = (float) (at - whole);
                    float a = ring[(int) (whole & SIZE - 1)];
                    float b = ring[(int) (whole + 1 & SIZE - 1)];
                    gain = Math.min(1.0F, gain + 1.0F / 240.0F);
                    out[i] = (a + (b - a) * part) * gain;
                    at += step;
                }
            }
        }
    }
}
