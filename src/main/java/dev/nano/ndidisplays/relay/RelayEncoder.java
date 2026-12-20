package dev.nano.ndidisplays.relay;

import java.awt.image.BufferedImage;
import java.awt.image.DataBufferInt;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.util.Arrays;

/**
 * Turns one source's frames into JPEGs for the relay. One per source and used by one thread: it
 * keeps its pictures from frame to frame, and stays silent while the source shows a still one.
 *
 * Given a byte budget per frame ({@link RelayBudget}), it steers toward it from frame to frame:
 * first JPEG quality, down to {@link #MIN_QUALITY}, then width, down to {@link #MIN_WIDTH}, and
 * back up the same way when there is room. The configured width and quality stay the ceiling.
 */
public final class RelayEncoder {

    /** A still picture is repeated this often, for viewers who just arrived or missed it. */
    private static final long REPEAT_MS = 500;
    static final float MIN_QUALITY = 0.3F;
    static final int MIN_WIDTH = 320;

    private BufferedImage sent;
    private BufferedImage next;
    private long sentAt;
    /** Current steering state; negative until the first frame. */
    private float quality = -1F;
    private int width = -1;

    /** The frame as a JPEG at most {@code maxWidth} wide, or null when viewers already have it. */
    public byte[] encode(ByteBuffer bgra, int width, int height, int stride, int maxWidth, float quality)
            throws IOException {
        return encode(bgra, width, height, stride, maxWidth, quality, 0);
    }

    /**
     * The frame as a JPEG, steered toward {@code budget} bytes (0: no budget, always the configured
     * width and quality), or null when viewers already have it.
     */
    public byte[] encode(ByteBuffer bgra, int srcWidth, int srcHeight, int stride, int maxWidth, float maxQuality,
                         int budget) throws IOException {
        maxQuality = Math.max(MIN_QUALITY, Math.min(1.0F, maxQuality));
        if (budget <= 0 || quality < 0F) {
            quality = maxQuality;
            width = maxWidth;
        }
        quality = Math.min(quality, maxQuality);
        width = Math.max(Math.min(MIN_WIDTH, maxWidth), Math.min(width, maxWidth));
        int[] dims = RelayCodec.scaledSize(srcWidth, srcHeight, width);
        if (next == null || next.getWidth() != dims[0] || next.getHeight() != dims[1]) {
            next = new BufferedImage(dims[0], dims[1], BufferedImage.TYPE_INT_RGB);
        }
        RelayCodec.scaleBgra(bgra, srcWidth, srcHeight, stride, dims[0], dims[1], pixels(next));
        long now = System.currentTimeMillis();
        if (sent != null && now - sentAt < REPEAT_MS && sent.getWidth() == dims[0] && sent.getHeight() == dims[1]
                && Arrays.equals(pixels(sent), pixels(next))) {
            return null;
        }
        byte[] jpeg = RelayCodec.encodeJpeg(next, quality);
        if (budget > 0) {
            steer(jpeg.length, budget, maxWidth, maxQuality, srcWidth);
        }
        BufferedImage spare = sent;
        sent = next;
        next = spare;
        sentAt = now;
        return jpeg;
    }

    /** Moves quality, then width, so the next frame lands nearer the budget. */
    private void steer(int size, int budget, int maxWidth, float maxQuality, int srcWidth) {
        double ratio = (double) budget / Math.max(1, size);
        if (ratio < 0.9 || ratio > 1.2) {
            // JPEG size falls off slower than quality: a damped step converges in a few frames
            // without see-sawing.
            quality = (float) Math.max(MIN_QUALITY, Math.min(maxQuality, quality * Math.pow(ratio, 0.6)));
        }
        int widest = Math.min(maxWidth, srcWidth);
        if (size > budget * 1.15 && quality <= MIN_QUALITY + 0.001F && width > MIN_WIDTH) {
            width = Math.max(MIN_WIDTH, Math.round(Math.min(width, widest) * 0.8F));
        } else if (size < budget * 0.55 && quality >= maxQuality - 0.001F && width < widest) {
            width = Math.min(widest, Math.round(width * 1.25F));
        }
    }

    /** Current quality, for tests and logs. */
    public float quality() {
        return quality;
    }

    /** Current width ceiling, for tests and logs. */
    public int width() {
        return width;
    }

    private static int[] pixels(BufferedImage image) {
        return ((DataBufferInt) image.getRaster().getDataBuffer()).getData();
    }
}
