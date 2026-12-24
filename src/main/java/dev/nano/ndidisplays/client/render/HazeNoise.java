package dev.nano.ndidisplays.client.render;

import com.mojang.blaze3d.platform.NativeImage;
import net.minecraft.client.renderer.texture.DynamicTexture;
import org.lwjgl.opengl.GL11C;

import java.util.Random;

/**
 * Random values the beam shader makes its smoke from. Green is red as it is {@value #DX}, {@value #DY}
 * further on, so one filtered lookup gives two neighbouring layers of a 3D noise at once: working the
 * eight corners out in the shader was most of what a beam cost.
 */
final class HazeNoise {

    private static final int SIZE = 256;
    private static final int DX = 37;
    private static final int DY = 17;
    private static DynamicTexture texture;

    private HazeNoise() {
    }

    static int texture() {
        if (texture == null) {
            byte[] values = new byte[SIZE * SIZE];
            new Random(7).nextBytes(values);
            NativeImage image = new NativeImage(SIZE, SIZE, false);
            for (int y = 0; y < SIZE; y++) {
                for (int x = 0; x < SIZE; x++) {
                    int red = values[y * SIZE + x] & 255;
                    int green = values[(y + DY) % SIZE * SIZE + (x + DX) % SIZE] & 255;
                    image.setPixelRGBA(x, y, 0xFF000000 | green << 8 | red);
                }
            }
            texture = new DynamicTexture(image);
            texture.bind();
            GL11C.glTexParameteri(GL11C.GL_TEXTURE_2D, GL11C.GL_TEXTURE_MIN_FILTER, GL11C.GL_LINEAR);
            GL11C.glTexParameteri(GL11C.GL_TEXTURE_2D, GL11C.GL_TEXTURE_MAG_FILTER, GL11C.GL_LINEAR);
            GL11C.glTexParameteri(GL11C.GL_TEXTURE_2D, GL11C.GL_TEXTURE_WRAP_S, GL11C.GL_REPEAT);
            GL11C.glTexParameteri(GL11C.GL_TEXTURE_2D, GL11C.GL_TEXTURE_WRAP_T, GL11C.GL_REPEAT);
        }
        return texture.getId();
    }
}
