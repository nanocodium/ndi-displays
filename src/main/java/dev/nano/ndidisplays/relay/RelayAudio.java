package dev.nano.ndidisplays.relay;

import me.walkerknapp.devolay.DevolayAudioFrame;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.FloatBuffer;

/**
 * NDI sound as the mod uses it: one channel. For the relay it is packed as IMA ADPCM, four bits a
 * sample, so 48 kHz costs 24 KB/s. Every block stands on its own.
 */
public final class RelayAudio {

    public static final int MIN_RATE = 8_000;
    public static final int MAX_RATE = 192_000;
    private static final int MAX_CHANNELS = 64;
    private static final int MAX_SAMPLES = 65_536;
    /** Samples in one block at most. */
    public static final int BLOCK = 16_000;
    private static final int HEADER = 4;
    public static final int MAX_BYTES = HEADER + BLOCK / 2;

    /** Below this, about -80 dB, a source counts as silent. */
    private static final float SILENCE = 1.0e-4F;
    private static final long SILENT_AFTER_MS = 1_000;

    public record Mono(float[] samples, int rate) {
    }

    private RelayAudio() {
    }

    /**
     * One channel of a captured frame, or null for a frame whose figures do not fit its data: they come
     * off the network. Of more than two channels the first pair is taken, the rest are other languages
     * or feeds.
     */
    public static Mono mono(DevolayAudioFrame frame) {
        ByteBuffer raw = frame.getData();
        int samples = frame.getSamples();
        int channels = frame.getChannels();
        int stride = frame.getChannelStride();
        int rate = frame.getSampleRate();
        if (raw == null || samples <= 0 || samples > MAX_SAMPLES || channels <= 0 || channels > MAX_CHANNELS
                || stride < samples * 4L || stride % 4 != 0 || rate < MIN_RATE || rate > MAX_RATE
                || raw.capacity() < (channels - 1L) * stride + samples * 4L) {
            return null;
        }
        ByteBuffer all = raw.duplicate().order(ByteOrder.nativeOrder());
        all.clear();
        FloatBuffer data = all.asFloatBuffer();
        float[] out = new float[samples];
        for (int i = 0; i < samples; i++) {
            float s = data.get(i);
            if (channels > 1) {
                s = (s + data.get(stride / 4 + i)) * 0.5F;
            }
            out[i] = Float.isFinite(s) ? Math.max(-1.0F, Math.min(1.0F, s)) : 0.0F;
        }
        return new Mono(out, rate);
    }

    /** Says when a source has gone quiet, so that silence is not sent. */
    public static final class Gate {
        private long lastSound = Long.MIN_VALUE / 2;

        public boolean open(float[] samples, long now) {
            for (float s : samples) {
                if (Math.abs(s) > SILENCE) {
                    lastSound = now;
                    break;
                }
            }
            return now - lastSound < SILENT_AFTER_MS;
        }
    }

    private static final int[] INDEX = {-1, -1, -1, -1, 2, 4, 6, 8};
    private static final int[] STEP = {
            7, 8, 9, 10, 11, 12, 13, 14, 16, 17, 19, 21, 23, 25, 28, 31, 34, 37, 41, 45, 50, 55, 60, 66, 73, 80, 88,
            97, 107, 118, 130, 143, 157, 173, 190, 209, 230, 253, 279, 307, 337, 371, 408, 449, 494, 544, 598, 658,
            724, 796, 876, 963, 1060, 1166, 1282, 1411, 1552, 1707, 1878, 2066, 2272, 2499, 2749, 3024, 3327, 3660,
            4026, 4428, 4871, 5358, 5894, 6484, 7132, 7845, 8630, 9493, 10442, 11487, 12635, 13899, 15289, 16818,
            18500, 20350, 22385, 24623, 27086, 29794, 32767};

    /** Packs the sound of one source. Holds its place on the step scale from block to block. */
    public static final class Encoder {
        private int predicted;
        private int index;

        public byte[] encode(float[] samples, int from, int count) {
            byte[] out = new byte[HEADER + (count + 1) / 2];
            out[0] = (byte) (predicted >> 8);
            out[1] = (byte) predicted;
            out[2] = (byte) index;
            out[3] = (byte) (count & 1);
            for (int i = 0; i < count; i++) {
                int target = Math.round(samples[from + i] * 32767.0F);
                int step = STEP[index];
                int diff = target - predicted;
                int nibble = 0;
                if (diff < 0) {
                    nibble = 8;
                    diff = -diff;
                }
                for (int bit = 4, part = step; bit > 0; bit >>= 1, part >>= 1) {
                    if (diff >= part) {
                        nibble |= bit;
                        diff -= part;
                    }
                }
                predicted = next(predicted, step, nibble);
                index = Math.max(0, Math.min(STEP.length - 1, index + INDEX[nibble & 7]));
                out[HEADER + i / 2] |= (byte) ((i & 1) == 0 ? nibble : nibble << 4);
            }
            return out;
        }
    }

    private static int next(int predicted, int step, int nibble) {
        int change = step >> 3;
        change += (nibble & 4) != 0 ? step : 0;
        change += (nibble & 2) != 0 ? step >> 1 : 0;
        change += (nibble & 1) != 0 ? step >> 2 : 0;
        return Math.max(-32768, Math.min(32767, (nibble & 8) != 0 ? predicted - change : predicted + change));
    }

    /** Unpacks a block; null when it is not one. */
    public static float[] decode(byte[] block) {
        if (block.length <= HEADER || block.length > MAX_BYTES || block[2] < 0 || block[2] >= STEP.length) {
            return null;
        }
        int count = (block.length - HEADER) * 2 - (block[3] & 1);
        int predicted = (short) ((block[0] & 255) << 8 | block[1] & 255);
        int index = block[2];
        float[] out = new float[count];
        for (int i = 0; i < count; i++) {
            int nibble = block[HEADER + i / 2] >> ((i & 1) * 4) & 15;
            predicted = next(predicted, STEP[index], nibble);
            index = Math.max(0, Math.min(STEP.length - 1, index + INDEX[nibble & 7]));
            out[i] = predicted / 32768.0F;
        }
        return out;
    }
}
