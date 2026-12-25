package dev.nano.ndidisplays.client.computer;

import com.mojang.blaze3d.platform.NativeImage;
import dev.nano.ndidisplays.client.computer.OsUi.Icon;
import com.google.gson.JsonObject;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.texture.DynamicTexture;
import org.lwjgl.glfw.GLFW;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.Arrays;
import java.util.Deque;

/**
 * Paint: a pixel canvas backed by a real texture. Strokes write into a NativeImage and re-upload,
 * so drawing costs almost nothing per frame no matter the canvas size, and Save writes an actual
 * PNG to disk and files it on the drive, where Images can open it again.
 */
class PaintApp extends OsApp {

    private enum Tool {BRUSH, RUBBER, BUCKET}

    private static final int CW = 320;
    private static final int CH = 180;
    private static final int PAPER = 0xFFFFFFFF;
    private static final int SIDE = 46;
    private static final int[] PALETTE = {
            0xFF15181E, 0xFFFFFFFF, 0xFF7B8494, 0xFF8A5A3C, 0xFFE5484D, 0xFFF2803A, 0xFFF5C83D,
            0xFF3FB66B, 0xFF1FA3B5, 0xFF2F7DF6, 0xFF8B5CF6, 0xFFE0468C};

    /** ARGB, a row after the other. */
    private final int[] pixels = new int[CW * CH];
    private final DynamicTexture canvas = new DynamicTexture(CW, CH, false);
    private final Deque<int[]> undo = new ArrayDeque<>();
    private Tool tool = Tool.BRUSH;
    private int colour = PALETTE[0];
    private double size = 0.15;
    private boolean drawing;
    private boolean changed = true;
    private int lastX;
    private int lastY;
    /** Where the canvas was drawn. */
    private int[] at = {0, 0, 1, 1};

    PaintApp(ComputerOS os) {
        super(os);
        Arrays.fill(pixels, PAPER);
    }

    @Override
    String title() {
        return "Paint";
    }

    @Override
    int preferredW() {
        return 400;
    }

    @Override
    int preferredH() {
        return 226;
    }

    private int radius() {
        return 1 + (int) Math.round(size * 19);
    }

    @Override
    void render(GuiGraphics g, int w, int h) {
        if (changed) {
            NativeImage image = canvas.getPixels();
            for (int i = 0; image != null && i < pixels.length; i++) {
                image.setPixelRGBA(i % CW, i / CW, abgr(pixels[i]));
            }
            canvas.upload();
            changed = false;
        }
        g.fill(0, 0, w, h, 0xFF121419);
        at = OsUi.whole(g, canvas.getId(), CW / (float) CH, SIDE + 6, 27, w - SIDE - 12, h - 33);

        g.fill(0, 21, SIDE, h, ComputerOS.C_SIDE);
        Icon[] icons = {Icon.BRUSH, Icon.RUBBER, Icon.BUCKET};
        for (Tool t : Tool.values()) {
            iconButton(g, 3 + t.ordinal() * 14, 25, 13, icons[t.ordinal()], tool == t, () -> tool = t);
        }
        for (int i = 0; i < PALETTE.length; i++) {
            int x = 5 + i % 2 * 19;
            int y = 44 + i / 2 * 19;
            if (PALETTE[i] == colour) {
                ui.round(g, x - 2, y - 2, 20, 20, 10, os.accent());
            }
            ui.framed(g, x, y, 16, 16, 8, PALETTE[i], 0xFF4A5261);
            int to = PALETTE[i];
            hit(x, y, 16, 16, () -> {
                colour = to;
                if (tool == Tool.RUBBER) {
                    tool = Tool.BRUSH;
                }
            });
        }

        toolbar(g, w);
        ui.text(g, "Size", 6, 6, ComputerOS.C_DIM);
        slider(g, 32, 4, 80, size, v -> size = v);
        float dot = Math.min(16, Math.max(2, radius() * 2.0F * at[2] / CW));
        ui.round(g, 128 - dot / 2, 10 - dot / 2, dot, dot, dot / 2, tool == Tool.RUBBER ? ComputerOS.C_DIM : colour);
        int x = button(g, w - 130, 3, "Undo", false, this::undo);
        x = button(g, x, 3, "Clear", false, () -> {
            remember();
            Arrays.fill(pixels, PAPER);
            changed = true;
        });
        button(g, x, 3, "Save", true, this::save);
    }

    private static int abgr(int argb) {
        return argb & 0xFF00FF00 | (argb & 255) << 16 | argb >> 16 & 255;
    }

    private void remember() {
        undo.push(pixels.clone());
        if (undo.size() > 20) {
            undo.removeLast();
        }
    }

    private void undo() {
        if (!undo.isEmpty()) {
            System.arraycopy(undo.pop(), 0, pixels, 0, pixels.length);
            changed = true;
        }
    }

    private int canvasX(int x) {
        return Math.floorDiv((x - at[0]) * CW, at[2]);
    }

    private int canvasY(int y) {
        return Math.floorDiv((y - at[1]) * CH, at[3]);
    }

    private void dab(int cx, int cy) {
        int r = radius();
        int ink = tool == Tool.RUBBER ? PAPER : colour;
        for (int y = Math.max(0, cy - r + 1); y < Math.min(CH, cy + r); y++) {
            for (int x = Math.max(0, cx - r + 1); x < Math.min(CW, cx + r); x++) {
                if ((x - cx) * (x - cx) + (y - cy) * (y - cy) < r * r) {
                    pixels[y * CW + x] = ink;
                }
            }
        }
        changed = true;
    }

    private void stroke(int cx, int cy) {
        int steps = Math.max(1, Math.max(Math.abs(cx - lastX), Math.abs(cy - lastY)));
        for (int i = 0; i <= steps; i++) {
            dab(lastX + (cx - lastX) * i / steps, lastY + (cy - lastY) * i / steps);
        }
        lastX = cx;
        lastY = cy;
    }

    private void pour(int cx, int cy) {
        if (cx < 0 || cy < 0 || cx >= CW || cy >= CH) {
            return;
        }
        int old = pixels[cy * CW + cx];
        if (old == colour) {
            return;
        }
        Deque<Integer> open = new ArrayDeque<>();
        open.push(cy * CW + cx);
        while (!open.isEmpty()) {
            int i = open.pop();
            if (pixels[i] != old) {
                continue;
            }
            pixels[i] = colour;
            if (i % CW > 0) {
                open.push(i - 1);
            }
            if (i % CW < CW - 1) {
                open.push(i + 1);
            }
            if (i >= CW) {
                open.push(i - CW);
            }
            if (i < CW * (CH - 1)) {
                open.push(i + CW);
            }
        }
        changed = true;
    }

    @Override
    void mouseDown(int x, int y, int button) {
        if (x < SIDE || y < 21) {
            return;
        }
        remember();
        lastX = canvasX(x);
        lastY = canvasY(y);
        if (tool == Tool.BUCKET) {
            pour(lastX, lastY);
        } else {
            drawing = true;
            dab(lastX, lastY);
        }
    }

    @Override
    void mouseMove(int x, int y) {
        if (drawing) {
            stroke(canvasX(x), canvasY(y));
        }
    }

    @Override
    void mouseUp(int x, int y, int button) {
        drawing = false;
    }

    @Override
    void scroll(double amount) {
        size = Math.max(0, Math.min(1, size + Math.signum(amount) * 0.05));
    }

    @Override
    void keyDown(int key, int mods) {
        if ((mods & GLFW.GLFW_MOD_CONTROL) != 0) {
            if (key == GLFW.GLFW_KEY_Z) {
                undo();
            } else if (key == GLFW.GLFW_KEY_S) {
                save();
            }
        }
    }

    private void save() {
        try (NativeImage image = new NativeImage(CW, CH, false)) {
            for (int i = 0; i < pixels.length; i++) {
                image.setPixelRGBA(i % CW, i / CW, abgr(pixels[i]));
            }
            Path dir = os.mc.gameDirectory.toPath().resolve("ndidisplays").resolve("computers");
            Files.createDirectories(dir);
            int n = 1;
            while (Files.exists(dir.resolve("painting_" + n + ".png"))) {
                n++;
            }
            Path out = dir.resolve("painting_" + n + ".png");
            image.writeToFile(out);
            os.saveFile("painting " + n + ".png", "image", out.toUri().toString());
            os.notify("Saved to Files");
        } catch (Exception e) {
            os.notify("Could not save: " + e.getMessage());
        }
    }

    @Override
    void onClose() {
        canvas.close();
    }

    @Override
    void save(JsonObject to) {
        // a letter for every pixel's colour: packed, an ordinary picture is a few kilobytes
        StringBuilder all = new StringBuilder(pixels.length);
        for (int pixel : pixels) {
            int i = 0;
            while (i < PALETTE.length - 1 && PALETTE[i] != pixel) {
                i++;
            }
            all.append((char) ('a' + i));
        }
        to.addProperty("pixels", all.toString());
        to.addProperty("tool", tool.ordinal());
        to.addProperty("colour", colour);
        to.addProperty("size", size);
    }

    @Override
    void load(JsonObject from, long shift) {
        String all = from.get("pixels").getAsString();
        for (int i = 0; i < Math.min(pixels.length, all.length()); i++) {
            pixels[i] = PALETTE[ComputerOS.clamp(all.charAt(i) - 'a', 0, PALETTE.length - 1)];
        }
        tool = Tool.values()[ComputerOS.clamp(from.get("tool").getAsInt(), 0, Tool.values().length - 1)];
        colour = from.get("colour").getAsInt() | 0xFF000000;
        size = Math.max(0, Math.min(1, from.get("size").getAsDouble()));
        changed = true;
    }
}
