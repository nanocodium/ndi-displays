package dev.nano.ndidisplays.client.computer;

import dev.nano.ndidisplays.client.computer.OsUi.Icon;
import com.google.gson.JsonObject;
import net.minecraft.client.gui.GuiGraphics;
import org.lwjgl.glfw.GLFW;

import java.time.LocalDateTime;

/** A show clock: countdown for whoever is on stage, stopwatch, time of day. Meant to be sent to a screen. */
class TimerApp extends OsApp {

    private static final String[] MODES = {"Countdown", "Stopwatch", "Clock"};
    private static final int AMBER = 0xFFF5B83D;

    private int mode;
    private long length = 5 * 60_000L;
    /** Time run before the last start. */
    private long gone;
    /** When it was last started, or 0 while it stands still. */
    private long since;

    TimerApp(ComputerOS os) {
        super(os);
    }

    @Override
    String title() {
        return "Timer";
    }

    @Override
    int preferredW() {
        return 300;
    }

    @Override
    int preferredH() {
        return 170;
    }

    private long elapsed() {
        return gone + (since == 0 ? 0 : System.currentTimeMillis() - since);
    }

    private void toggle() {
        if (since == 0) {
            since = System.currentTimeMillis();
        } else {
            gone = elapsed();
            since = 0;
        }
    }

    private void reset() {
        gone = 0;
        since = 0;
    }

    private void add(long ms) {
        length = Math.max(0, Math.min(99 * 60_000L, length + ms));
    }

    @Override
    void render(GuiGraphics g, int w, int h) {
        boolean full = os.isFull(this);
        boolean controls = !full || !os.pointerIdle();
        long left = length - elapsed();
        int colour = ComputerOS.C_TEXT;
        String shown;
        if (mode == 2) {
            shown = os.clock(LocalDateTime.now());
        } else if (mode == 1) {
            shown = format(elapsed());
        } else {
            // rounded up, so it shows 5:00 for its whole first second and 0:00 only when it is over
            shown = left > 0 ? format(left + 999) : "-" + format(-left);
            colour = left <= 0 ? System.currentTimeMillis() % 1000 < 600 ? ComputerOS.C_RED : 0xFF7A2A2D
                    : left <= Math.min(60_000L, length / 4) ? AMBER : ComputerOS.C_TEXT;
        }
        int top = full ? 0 : 20;
        int bottom = full ? h : h - 24;
        g.fill(0, 0, w, h, full ? 0xFF000000 : ComputerOS.C_WIN);
        int scale = 1;
        for (int s : new int[]{2, 3, 4, 6, 9}) {
            if (ui.bigWidth(shown, s) <= w - 16 && 9 * s <= bottom - top - (mode == 0 ? 14 : 4)) {
                scale = s;
            }
        }
        ui.big(g, shown, (w - ui.bigWidth(shown, scale)) / 2, (top + bottom - 9 * scale) / 2, scale, colour);
        if (mode == 0 && length > 0) {
            int bw = w - 40;
            int by = bottom - (full ? 24 : 8);
            ui.round(g, 20, by, bw, 4, 2, ComputerOS.C_KEY);
            ui.round(g, 20, by, Math.round(bw * Math.max(0, Math.min(1, left / (float) length))), 4, 2, colour == ComputerOS.C_TEXT ? os.accent() : colour);
        }
        if (!controls) {
            return;
        }
        int x = 6;
        for (int i = 0; i < MODES.length; i++) {
            int to = i;
            x = button(g, x, 4, MODES[i], mode == i, () -> {
                mode = to;
                reset();
            });
        }
        if (!full) {
            iconButton(g, w - 20, 3, 16, Icon.FULL, false, () -> os.toggleFull(this));
        }
        if (mode == 2) {
            return;
        }
        int y = h - 18;
        x = button(g, 6, y, since == 0 ? "Start" : "Pause", true, this::toggle);
        x = button(g, x, y, "Reset", false, this::reset);
        if (mode == 0) {
            x += 8;
            x = button(g, x, y, "-1 min", false, () -> add(-60_000));
            x = button(g, x, y, "+1 min", false, () -> add(60_000));
            button(g, x, y, "+10 s", false, () -> add(10_000));
        }
    }

    private static String format(long ms) {
        long s = ms / 1000;
        return s >= 3600 ? String.format("%d:%02d:%02d", s / 3600, s / 60 % 60, s % 60) : String.format("%d:%02d", s / 60, s % 60);
    }

    @Override
    void scroll(double amount) {
        if (mode == 0) {
            add((long) Math.signum(amount) * 10_000);
        }
    }

    @Override
    void keyDown(int key, int mods) {
        if (key == GLFW.GLFW_KEY_SPACE) {
            toggle();
        } else if (key == GLFW.GLFW_KEY_R) {
            reset();
        }
    }

    @Override
    void save(JsonObject to) {
        to.addProperty("mode", mode);
        to.addProperty("length", length);
        to.addProperty("gone", gone);
        to.addProperty("since", since);
    }

    @Override
    void load(JsonObject from, long shift) {
        mode = ComputerOS.clamp(from.get("mode").getAsInt(), 0, MODES.length - 1);
        length = Math.max(0, Math.min(99 * 60_000L, from.get("length").getAsLong()));
        gone = from.get("gone").getAsLong();
        since = from.get("since").getAsLong();
        if (since != 0) {
            since += shift;
        }
    }
}
