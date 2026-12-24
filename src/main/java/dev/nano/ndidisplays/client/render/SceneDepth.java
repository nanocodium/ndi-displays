package dev.nano.ndidisplays.client.render;

import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import org.lwjgl.opengl.GL11C;
import org.lwjgl.opengl.GL14C;
import org.lwjgl.opengl.GL15C;
import org.lwjgl.opengl.GL21C;
import org.lwjgl.opengl.GL30C;

/**
 * A copy of the depth of what has been drawn so far, for light in the air to stop at. A shader may
 * not read the depth buffer it is drawing against, hence the copy. It is taken from whatever is being
 * drawn into: the player's view, a camera's, or another mod's.
 */
final class SceneDepth {

    private static int texture;
    private static int width;
    private static int height;
    /** While several beams are drawn one after the other, and nothing solid between them, one copy does for all. */
    private static boolean sharing;
    private static int copiedFrom = -1;
    private static int copiedWidth;
    private static int copiedHeight;

    private SceneDepth() {
    }

    static void shared(boolean on) {
        sharing = on;
        stale();
    }

    /** No projector is left to need it. */
    static void free() {
        if (texture != 0) {
            GlStateManager._deleteTexture(texture);
            texture = 0;
            width = 0;
            height = 0;
            stale();
        }
    }

    /** Something solid has been drawn: the next beam needs a new copy. */
    static void stale() {
        copiedFrom = -1;
    }

    /** @return a depth texture; the pixel at gl_FragCoord is the one behind the fragment */
    static int copy() {
        RenderSystem.assertOnRenderThread();
        int w = GlStateManager.Viewport.x() + GlStateManager.Viewport.width();
        int h = GlStateManager.Viewport.y() + GlStateManager.Viewport.height();
        int draw = GL11C.glGetInteger(GL30C.GL_DRAW_FRAMEBUFFER_BINDING);
        if (sharing && texture != 0 && copiedFrom == draw && copiedWidth == w && copiedHeight == h) {
            return texture;
        }
        copiedFrom = draw;
        copiedWidth = w;
        copiedHeight = h;
        if (texture == 0) {
            texture = GlStateManager._genTexture();
        }
        GlStateManager._bindTexture(texture);
        if (w > width || h > height) {
            // Only ever grows: cameras of other sizes take turns with the window.
            width = Math.max(w, width);
            height = Math.max(h, height);
            GL15C.glBindBuffer(GL21C.GL_PIXEL_UNPACK_BUFFER, 0);
            GL11C.glTexImage2D(GL11C.GL_TEXTURE_2D, 0, GL30C.GL_DEPTH_COMPONENT32F, width, height, 0,
                    GL11C.GL_DEPTH_COMPONENT, GL11C.GL_FLOAT, (java.nio.ByteBuffer) null);
            GL11C.glTexParameteri(GL11C.GL_TEXTURE_2D, GL11C.GL_TEXTURE_MIN_FILTER, GL11C.GL_NEAREST);
            GL11C.glTexParameteri(GL11C.GL_TEXTURE_2D, GL11C.GL_TEXTURE_MAG_FILTER, GL11C.GL_NEAREST);
            GL11C.glTexParameteri(GL11C.GL_TEXTURE_2D, GL14C.GL_TEXTURE_COMPARE_MODE, GL11C.GL_NONE);
        }
        int read = GL11C.glGetInteger(GL30C.GL_READ_FRAMEBUFFER_BINDING);
        if (read != draw) {
            GL30C.glBindFramebuffer(GL30C.GL_READ_FRAMEBUFFER, draw);
        }
        GL11C.glCopyTexSubImage2D(GL11C.GL_TEXTURE_2D, 0, 0, 0, 0, 0, w, h);
        if (read != draw) {
            GL30C.glBindFramebuffer(GL30C.GL_READ_FRAMEBUFFER, read);
        }
        return texture;
    }
}
