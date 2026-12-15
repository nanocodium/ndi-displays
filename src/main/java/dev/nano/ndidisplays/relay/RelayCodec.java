package dev.nano.ndidisplays.relay;

import javax.imageio.IIOImage;
import javax.imageio.ImageIO;
import javax.imageio.ImageWriteParam;
import javax.imageio.ImageReader;
import javax.imageio.ImageWriter;
import javax.imageio.stream.MemoryCacheImageInputStream;
import javax.imageio.stream.MemoryCacheImageOutputStream;
import java.awt.image.BufferedImage;
import java.awt.image.DataBufferByte;
import java.awt.image.DataBufferInt;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.Iterator;

/**
 * Frame codec for the server relay, shared by the dedicated server and the client.
 *
 * JPEG, because both sides already have an encoder and a decoder in the JDK, a 960-wide frame
 * is tens of kilobytes instead of two megabytes raw, and each frame stands alone: a dropped
 * frame costs one frame, never a smeared GOP. Only java.desktop is used, so this loads on a
 * headless dedicated server with no LWJGL on the classpath.
 */
public final class RelayCodec {

    private RelayCodec() {
    }

    /** Target size for a frame scaled down to {@code maxWidth}, keeping aspect and even sizes. */
    public static int[] scaledSize(int width, int height, int maxWidth) {
        if (width <= maxWidth) {
            return new int[]{width, height};
        }
        int w = Math.max(2, maxWidth & ~1);
        int h = Math.max(2, (int) Math.round((double) height * w / width) & ~1);
        return new int[]{w, h};
    }

    /**
     * BGRA (as NDI and the GL upload use it) to packed 0xRRGGBB at the target size. Each output
     * pixel averages a 2x2 tap pattern inside its source footprint, which is enough to keep
     * LED-wall content and text from shimmering at a 2:1 reduction without a full box filter.
     */
    public static int[] scaleBgra(ByteBuffer src, int srcW, int srcH, int stride, int dstW, int dstH) {
        return scaleBgra(src, srcW, srcH, stride, dstW, dstH, new int[dstW * dstH]);
    }

    static int[] scaleBgra(ByteBuffer src, int srcW, int srcH, int stride, int dstW, int dstH, int[] out) {
        ByteBuffer in = src.duplicate().order(ByteOrder.LITTLE_ENDIAN);
        int limit = in.limit();
        if (dstW == srcW && dstH == srcH) {
            for (int y = 0; y < dstH; y++) {
                int row = y * stride;
                int o = y * dstW;
                for (int x = 0; x < dstW; x++) {
                    int off = row + x * 4;
                    out[o + x] = off + 3 < limit ? in.getInt(off) & 0xFFFFFF : 0;
                }
            }
            return out;
        }
        double sx = (double) srcW / dstW;
        double sy = (double) srcH / dstH;
        for (int y = 0; y < dstH; y++) {
            int y0 = Math.min(srcH - 1, (int) ((y + 0.25) * sy));
            int y1 = Math.min(srcH - 1, (int) ((y + 0.75) * sy));
            int o = y * dstW;
            for (int x = 0; x < dstW; x++) {
                int x0 = Math.min(srcW - 1, (int) ((x + 0.25) * sx));
                int x1 = Math.min(srcW - 1, (int) ((x + 0.75) * sx));
                int a = pixel(in, limit, y0 * stride + x0 * 4);
                int b = pixel(in, limit, y0 * stride + x1 * 4);
                int c = pixel(in, limit, y1 * stride + x0 * 4);
                int d = pixel(in, limit, y1 * stride + x1 * 4);
                int r = (((a >> 16) & 0xFF) + ((b >> 16) & 0xFF) + ((c >> 16) & 0xFF) + ((d >> 16) & 0xFF) + 2) >> 2;
                int g = (((a >> 8) & 0xFF) + ((b >> 8) & 0xFF) + ((c >> 8) & 0xFF) + ((d >> 8) & 0xFF) + 2) >> 2;
                int bl = ((a & 0xFF) + (b & 0xFF) + (c & 0xFF) + (d & 0xFF) + 2) >> 2;
                out[o + x] = (r << 16) | (g << 8) | bl;
            }
        }
        return out;
    }

    private static int pixel(ByteBuffer in, int limit, int off) {
        // A little-endian read of B,G,R,A bytes is 0xAARRGGBB.
        return off >= 0 && off + 3 < limit ? in.getInt(off) & 0xFFFFFF : 0;
    }

    /** One JPEG writer per thread: creating one per frame costs more than encoding a small frame. */
    private static final ThreadLocal<ImageWriter> WRITER = ThreadLocal.withInitial(() -> {
        Iterator<ImageWriter> writers = ImageIO.getImageWritersByFormatName("jpeg");
        if (!writers.hasNext()) {
            throw new IllegalStateException("no JPEG encoder in this JVM");
        }
        return writers.next();
    });

    /** Packed 0xRRGGBB to a baseline JPEG. */
    public static byte[] encodeJpeg(int[] rgb, int width, int height, float quality) throws IOException {
        BufferedImage image = new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB);
        int[] dst = ((DataBufferInt) image.getRaster().getDataBuffer()).getData();
        System.arraycopy(rgb, 0, dst, 0, Math.min(rgb.length, dst.length));
        return encodeJpeg(image, quality);
    }

    static byte[] encodeJpeg(BufferedImage image, float quality) throws IOException {
        ImageWriter writer = WRITER.get();
        ImageWriteParam param = writer.getDefaultWriteParam();
        param.setCompressionMode(ImageWriteParam.MODE_EXPLICIT);
        param.setCompressionQuality(Math.max(0.05F, Math.min(1.0F, quality)));
        ByteArrayOutputStream bytes = new ByteArrayOutputStream(64 * 1024);
        try (MemoryCacheImageOutputStream out = new MemoryCacheImageOutputStream(bytes)) {
            writer.setOutput(out);
            writer.write(null, new IIOImage(image, null, null), param);
        } finally {
            writer.setOutput(null);
        }
        return bytes.toByteArray();
    }

    /** A decoded frame as tightly packed BGRA, ready for the GL upload path. */
    public record Decoded(int width, int height, byte[] bgra) {
    }

    /** The largest picture a relay may send; the bytes come from another player. */
    private static final int MAX_WIDTH = 3840;
    private static final int MAX_HEIGHT = 4320;

    /** Looks at the size before anything is unpacked: a tiny file can claim gigabytes of pixels. */
    private static BufferedImage read(byte[] jpeg) throws IOException {
        Iterator<ImageReader> readers = ImageIO.getImageReadersByFormatName("jpeg");
        if (!readers.hasNext()) {
            return null;
        }
        ImageReader reader = readers.next();
        try (MemoryCacheImageInputStream in = new MemoryCacheImageInputStream(new ByteArrayInputStream(jpeg))) {
            reader.setInput(in, true, true);
            if (reader.getWidth(0) > MAX_WIDTH || reader.getHeight(0) > MAX_HEIGHT) {
                return null;
            }
            return reader.read(0);
        } finally {
            reader.dispose();
        }
    }

    /** JPEG to tightly packed BGRA, or null when the bytes are not a readable image. */
    public static Decoded decodeJpeg(byte[] jpeg) throws IOException {
        return decodeJpeg(jpeg, null);
    }

    /** As {@link #decodeJpeg(byte[])}, into {@code reuse} when that is exactly the right size. */
    public static Decoded decodeJpeg(byte[] jpeg, byte[] reuse) throws IOException {
        BufferedImage image = read(jpeg);
        if (image == null) {
            return null;
        }
        int w = image.getWidth();
        int h = image.getHeight();
        byte[] out = reuse != null && reuse.length == w * h * 4 ? reuse : new byte[w * h * 4];
        if (image.getType() == BufferedImage.TYPE_3BYTE_BGR
                && image.getRaster().getDataBuffer() instanceof DataBufferByte buffer
                && buffer.getData().length >= w * h * 3) {
            // The JDK decodes colour JPEGs straight into B,G,R triplets: just widen to BGRA.
            byte[] bgr = buffer.getData();
            for (int i = 0, j = 0, n = w * h; i < n; i++, j += 3) {
                int o = i * 4;
                out[o] = bgr[j];
                out[o + 1] = bgr[j + 1];
                out[o + 2] = bgr[j + 2];
                out[o + 3] = (byte) 0xFF;
            }
        } else {
            int[] argb = image.getRGB(0, 0, w, h, null, 0, w);
            for (int i = 0; i < argb.length; i++) {
                int p = argb[i];
                int o = i * 4;
                out[o] = (byte) p;
                out[o + 1] = (byte) (p >> 8);
                out[o + 2] = (byte) (p >> 16);
                out[o + 3] = (byte) 0xFF;
            }
        }
        return new Decoded(w, h, out);
    }
}
