package dev.nano.ndidisplays.client.computer;

import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexFormat;
import dev.nano.ndidisplays.NdiDisplays;
import dev.nano.ndidisplays.client.gui.SmoothFont;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.resources.ResourceLocation;
import org.joml.Matrix4f;

import java.util.ArrayDeque;
import java.util.Deque;

/**
 * What the desktop is drawn with: rounded shapes, soft shadows, icons, and text that lands on the
 * output's own pixels. Icons and font definitions come from tools/os/art.py.
 */
final class OsUi {

    /** Cells of the icon sheet, in its order. */
    enum Icon {
        BROWSER, NOTES, FILES, PAINT, IMAGES, MUSIC, MONITOR, TERMINAL, SETTINGS, CALCULATOR, TIMER, PROMPTER,
        SEARCH, START, CLOSE, LEFT, RIGHT, UP, DOWN, RELOAD, PLAY, PAUSE, STOP, NEXT, PREVIOUS, BIN, PLUS, MINUS,
        TICK, AIR, LOCK, POWER, GEAR, PAGE, PICTURE, POINTER, FULL, RESTORE, BRUSH, RUBBER, BUCKET, DISC, SHADOW
    }

    static final int WHITE = 0xFFFFFFFF;
    private static final int GRID = 8;
    private static final float CELL = 96.0F;
    private static final ResourceLocation ICONS = new ResourceLocation(NdiDisplays.MODID, "textures/os/icons.png");
    private static final ResourceLocation ICONS_SMALL = new ResourceLocation(NdiDisplays.MODID, "textures/os/icons_small.png");

    final SmoothFont font;
    /** Output pixels to one point of the layout. */
    int pixels = 2;
    private int outputHeight = 720;
    private final Deque<int[]> clips = new ArrayDeque<>();

    OsUi() {
        font = new SmoothFont();
    }

    void begin(int pixels, int outputHeight) {
        this.pixels = pixels;
        font.setDensity(pixels);
        this.outputHeight = outputHeight;
        clips.clear();
    }

    // ------------------------------------------------------------------ text

    void text(GuiGraphics g, String text, int x, int y, int colour) {
        g.drawString(font, text, x, y, colour, false);
    }

    /** Cut to fit, with dots to show for it. */
    void text(GuiGraphics g, String text, int x, int y, int width, int colour) {
        text(g, fit(text, width), x, y, colour);
    }

    String fit(String text, int width) {
        if (font.width(text) <= width) {
            return text;
        }
        return font.plainSubstrByWidth(text, Math.max(0, width - font.width("…"))) + "…";
    }

    void centred(GuiGraphics g, String text, int x, int y, int colour) {
        g.drawString(font, text, x - font.width(text) / 2, y, colour, false);
    }

    /** Text a whole number of times larger, still sharp. */
    void big(GuiGraphics g, String text, int x, int y, int scale, int colour) {
        g.flush();
        font.setDensity(pixels * scale);
        g.pose().pushPose();
        g.pose().translate(x, y, 0);
        g.pose().scale(scale, scale, 1);
        g.drawString(font, text, 0, 0, colour, false);
        g.pose().popPose();
        g.flush();
        font.setDensity(pixels);
    }

    int bigWidth(String text, int scale) {
        return font.width(text) * scale;
    }

    // ------------------------------------------------------------------ shapes

    void icon(GuiGraphics g, Icon icon, float x, float y, float size, int colour) {
        sheet(size * pixels <= 56);
        begin();
        cell(g, icon, x, y, x + size, y + size, 0, 0, CELL, CELL, colour);
        end();
    }

    void round(GuiGraphics g, float x, float y, float w, float h, float r, int colour) {
        if (w <= 0 || h <= 0) {
            return;
        }
        r = Math.min(r, Math.min(w, h) / 2);
        sheet(false);
        begin();
        // the disc is 88 across in the middle of its cell; its centre makes the straight parts
        nine(g, Icon.DISC, x, y, x + w, y + h, r, 4, 48, 48, 92, colour);
        end();
    }

    /** A rounded outline: the shape in the line's colour with the shape in the fill's colour on it. */
    void framed(GuiGraphics g, float x, float y, float w, float h, float r, int fill, int line) {
        float edge = 1.0F / Math.min(pixels, 2);
        round(g, x, y, w, h, r, line);
        round(g, x + edge, y + edge, w - edge * 2, h - edge * 2, r - edge, fill);
    }

    void shadow(GuiGraphics g, float x, float y, float w, float h, float spread, float strength) {
        sheet(false);
        begin();
        nine(g, Icon.SHADOW, x - spread, y - spread * 0.7F, x + w + spread, y + h + spread * 1.3F,
                Math.min(spread * 2, Math.min(w, h) / 2 + spread), 8, 47, 49, 88, (int) (strength * 255) << 24);
        end();
    }

    /** Corners of size r keep their shape, the middle is stretched. u0..um and un..u1 are the sheet's corners. */
    private static void nine(GuiGraphics g, Icon icon, float x0, float y0, float x1, float y1, float r,
                             float u0, float um, float un, float u1, int colour) {
        float[] x = {x0, x0 + r, x1 - r, x1};
        float[] y = {y0, y0 + r, y1 - r, y1};
        float[] u = {u0, um, un, u1};
        for (int i = 0; i < 3; i++) {
            for (int j = 0; j < 3; j++) {
                if (x[i + 1] > x[i] && y[j + 1] > y[j]) {
                    cell(g, icon, x[i], y[j], x[i + 1], y[j + 1], u[i], u[j], u[i + 1], u[j + 1], colour);
                }
            }
        }
    }

    private static void sheet(boolean small) {
        RenderSystem.setShaderTexture(0, Minecraft.getInstance().getTextureManager()
                .getTexture(small ? ICONS_SMALL : ICONS).getId());
    }

    private static void begin() {
        RenderSystem.setShader(GameRenderer::getPositionTexColorShader);
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        RenderSystem.disableDepthTest();
        Tesselator.getInstance().getBuilder().begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_TEX_COLOR);
    }

    private static void end() {
        BufferUploader.drawWithShader(Tesselator.getInstance().getBuilder().end());
    }

    private static void cell(GuiGraphics g, Icon icon, float x0, float y0, float x1, float y1,
                             float u0, float v0, float u1, float v1, int colour) {
        float all = CELL * GRID;
        float cu = icon.ordinal() % GRID * CELL;
        float cv = icon.ordinal() / GRID * CELL;
        quad(g, x0, y0, x1, y1, (cu + u0) / all, (cv + v0) / all, (cu + u1) / all, (cv + v1) / all, colour);
    }

    private static void quad(GuiGraphics g, float x0, float y0, float x1, float y1,
                             float u0, float v0, float u1, float v1, int colour) {
        Matrix4f at = g.pose().last().pose();
        BufferBuilder b = Tesselator.getInstance().getBuilder();
        b.vertex(at, x0, y1, 0).uv(u0, v1).color(colour).endVertex();
        b.vertex(at, x1, y1, 0).uv(u1, v1).color(colour).endVertex();
        b.vertex(at, x1, y0, 0).uv(u1, v0).color(colour).endVertex();
        b.vertex(at, x0, y0, 0).uv(u0, v0).color(colour).endVertex();
    }

    // ------------------------------------------------------------------ pictures

    /** A top-down texture stretched over the box. */
    static void picture(GuiGraphics g, int texture, float x, float y, float w, float h) {
        picture(g, texture, x, y, w, h, 0, 0, 1, 1);
    }

    private static void picture(GuiGraphics g, int texture, float x, float y, float w, float h,
                                float u0, float v0, float u1, float v1) {
        if (texture == 0) {
            return;
        }
        g.flush();
        RenderSystem.setShaderTexture(0, texture);
        begin();
        // whatever its alpha says, a picture is opaque
        RenderSystem.disableBlend();
        quad(g, x, y, x + w, y + h, u0, v0, u1, v1, WHITE);
        end();
        RenderSystem.enableBlend();
    }

    /** All of the picture, as large as fits. Returns {x, y, w, h}. */
    static int[] whole(GuiGraphics g, int texture, float aspect, int x, int y, int w, int h) {
        int pw = Math.min(w, Math.round(h * aspect));
        int ph = Math.max(1, Math.round(pw / aspect));
        int[] at = {x + (w - pw) / 2, y + (h - ph) / 2, pw, ph};
        picture(g, texture, at[0], at[1], pw, ph);
        return at;
    }

    /** Fills the box, cutting off what sticks out. */
    static void cover(GuiGraphics g, int texture, float aspect, int x, int y, int w, int h) {
        float box = w / (float) h;
        float du = Math.min(1, box / aspect) / 2;
        float dv = Math.min(1, aspect / box) / 2;
        picture(g, texture, x, y, w, h, 0.5F - du, 0.5F - dv, 0.5F + du, 0.5F + dv);
    }

    // ------------------------------------------------------------------ clipping

    /**
     * Keeps what follows inside the box, and inside any box already set. GuiGraphics has this too,
     * but measures it in the game window, which this is not.
     */
    void clip(GuiGraphics g, int x, int y, int w, int h) {
        g.flush();
        Matrix4f at = g.pose().last().pose();
        int x0 = Math.round(at.m30()) + x;
        int y0 = Math.round(at.m31()) + y;
        int x1 = x0 + w;
        int y1 = y0 + h;
        if (!clips.isEmpty()) {
            int[] outer = clips.peek();
            x0 = Math.max(x0, outer[0]);
            y0 = Math.max(y0, outer[1]);
            x1 = Math.min(x1, outer[2]);
            y1 = Math.min(y1, outer[3]);
        }
        clips.push(new int[]{x0, y0, Math.max(x0, x1), Math.max(y0, y1)});
        scissor();
    }

    void unclip(GuiGraphics g) {
        g.flush();
        clips.pop();
        scissor();
    }

    /** After a window drew: whatever it left set. */
    void unclipAll(GuiGraphics g, int keep) {
        g.flush();
        while (clips.size() > keep) {
            clips.pop();
        }
        scissor();
    }

    int clipDepth() {
        return clips.size();
    }

    private void scissor() {
        if (clips.isEmpty()) {
            GlStateManager._disableScissorTest();
            return;
        }
        int[] c = clips.peek();
        GlStateManager._enableScissorTest();
        GlStateManager._scissorBox(c[0] * pixels, outputHeight - c[3] * pixels, (c[2] - c[0]) * pixels, (c[3] - c[1]) * pixels);
    }
}
