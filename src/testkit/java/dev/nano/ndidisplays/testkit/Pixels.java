package dev.nano.ndidisplays.testkit;

import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.platform.NativeImage;

import java.io.IOException;

/** A framebuffer read back for comparison. Render thread only. */
final class Pixels {
    final int width;
    final int height;
    /** ABGR, top row first. */
    final int[] abgr;

    private Pixels(int width, int height, int[] abgr) {
        this.width = width;
        this.height = height;
        this.abgr = abgr;
    }

    static Pixels of(RenderTarget target) {
        try (NativeImage image = new NativeImage(target.width, target.height, false)) {
            target.bindRead();
            image.downloadTexture(0, true);
            target.unbindRead();
            image.flipY();
            return new Pixels(target.width, target.height, image.getPixelsRGBA());
        }
    }

    /** Share of pixels, 0..1, where any channel differs by more than {@code tolerance}. */
    double changed(Pixels other, int tolerance) {
        if (other.width != width || other.height != height) {
            return 1.0;
        }
        int count = 0;
        for (int i = 0; i < abgr.length; i++) {
            if (distance(abgr[i], other.abgr[i]) > tolerance) {
                count++;
            }
        }
        return count / (double) abgr.length;
    }

    /** Share of pixels, 0..1, close to the given colour. */
    double share(int r, int g, int b, int tolerance) {
        int wanted = 0xFF000000 | b << 16 | g << 8 | r;
        int count = 0;
        for (int pixel : abgr) {
            if (distance(pixel, wanted) <= tolerance) {
                count++;
            }
        }
        return count / (double) abgr.length;
    }

    /** Share of pixels dominated by one channel (0 red, 1 green, 2 blue): survives shading and fog. */
    double dominated(int channel) {
        int count = 0;
        for (int pixel : abgr) {
            int[] c = {pixel & 0xFF, pixel >> 8 & 0xFF, pixel >> 16 & 0xFF};
            int rest = Math.max(c[(channel + 1) % 3], c[(channel + 2) % 3]);
            if (c[channel] > 40 && c[channel] > rest * 2) {
                count++;
            }
        }
        return count / (double) abgr.length;
    }

    /** How much neighbouring pixels differ around the middle of the picture: LEDs with gaps against a plain picture. */
    double roughness() {
        long sum = 0;
        int count = 0;
        for (int y = height * 2 / 5; y < height * 3 / 5; y++) {
            for (int x = width * 2 / 5; x < width * 3 / 5; x++) {
                sum += distance(abgr[y * width + x], abgr[y * width + x + 1]);
                count++;
            }
        }
        return sum / (double) count;
    }

    private static int distance(int a, int b) {
        return Math.max(Math.abs((a & 0xFF) - (b & 0xFF)),
                Math.max(Math.abs((a >> 8 & 0xFF) - (b >> 8 & 0xFF)),
                        Math.abs((a >> 16 & 0xFF) - (b >> 16 & 0xFF))));
    }

    void save(String name) {
        try (NativeImage image = new NativeImage(width, height, false)) {
            for (int y = 0; y < height; y++) {
                for (int x = 0; x < width; x++) {
                    image.setPixelRGBA(x, y, abgr[y * width + x] | 0xFF000000);
                }
            }
            image.writeToFile(Engine.artifact(name + ".png"));
        } catch (IOException e) {
            Testkit.LOG.warn("[testkit] could not save {}", name, e);
        }
    }
}
