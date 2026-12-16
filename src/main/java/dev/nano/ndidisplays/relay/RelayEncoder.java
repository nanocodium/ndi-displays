package dev.nano.ndidisplays.relay;

import java.awt.image.BufferedImage;
import java.awt.image.DataBufferInt;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.util.Arrays;

/**
 * Turns one source's frames into JPEGs for the relay. One per source and used by one thread: it
 * keeps its pictures from frame to frame, and stays silent while the source shows a still one.
 */
public final class RelayEncoder {

    /** A still picture is repeated this often, for viewers who just arrived or missed it. */
    private static final long REPEAT_MS = 500;

    private BufferedImage sent;
    private BufferedImage next;
    private long sentAt;

    /** The frame as a JPEG at most {@code maxWidth} wide, or null when viewers already have it. */
    public byte[] encode(ByteBuffer bgra, int width, int height, int stride, int maxWidth, float quality)
            throws IOException {
        int[] dims = RelayCodec.scaledSize(width, height, maxWidth);
        if (next == null || next.getWidth() != dims[0] || next.getHeight() != dims[1]) {
            next = new BufferedImage(dims[0], dims[1], BufferedImage.TYPE_INT_RGB);
        }
        RelayCodec.scaleBgra(bgra, width, height, stride, dims[0], dims[1], pixels(next));
        long now = System.currentTimeMillis();
        if (sent != null && now - sentAt < REPEAT_MS && sent.getWidth() == dims[0] && sent.getHeight() == dims[1]
                && Arrays.equals(pixels(sent), pixels(next))) {
            return null;
        }
        byte[] jpeg = RelayCodec.encodeJpeg(next, quality);
        BufferedImage spare = sent;
        sent = next;
        next = spare;
        sentAt = now;
        return jpeg;
    }

    private static int[] pixels(BufferedImage image) {
        return ((DataBufferInt) image.getRaster().getDataBuffer()).getData();
    }
}
