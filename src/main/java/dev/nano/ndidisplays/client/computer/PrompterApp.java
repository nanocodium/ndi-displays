package dev.nano.ndidisplays.client.computer;

import dev.nano.ndidisplays.client.computer.OsUi.Icon;
import com.google.gson.JsonObject;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Style;
import org.lwjgl.glfw.GLFW;

import java.util.ArrayList;
import java.util.List;

/** Rolls a note from the drive up the screen in large type for whoever is speaking. */
class PrompterApp extends OsApp {

    private static final int[] SIZES = {2, 3, 4, 6};

    private String script = "";
    private String text = "";
    private int size = 1;
    private double speed = 0.35;
    /** How far it had rolled when it last started, in points. */
    private double at;
    /** When it last started, or 0 while it stands still. */
    private long since;

    private List<String> lines = List.of();
    private String wrapped = "";
    private int wrappedW;
    private int wrappedSize;

    PrompterApp(ComputerOS os) {
        super(os);
    }

    @Override
    String title() {
        return script.isEmpty() ? "Prompter" : "Prompter: " + script;
    }

    @Override
    int preferredW() {
        return 360;
    }

    @Override
    int preferredH() {
        return 220;
    }

    void load(String name, String content) {
        script = name;
        text = content;
        at = 0;
        since = 0;
    }

    private void wrap(int w) {
        int scale = SIZES[size];
        if (text.equals(wrapped) && w == wrappedW && scale == wrappedSize) {
            return;
        }
        wrapped = text;
        wrappedW = w;
        wrappedSize = scale;
        lines = new ArrayList<>();
        for (String line : text.split("\n", -1)) {
            if (line.isEmpty()) {
                lines.add("");
            } else {
                ui.font.getSplitter().splitLines(line, Math.max(20, w / scale), Style.EMPTY).forEach(l -> lines.add(l.getString()));
            }
        }
    }

    @Override
    void render(GuiGraphics g, int w, int h) {
        g.fill(0, 0, w, h, 0xFF000000);
        if (script.isEmpty()) {
            choose(g, w, h);
            return;
        }
        int scale = SIZES[size];
        int step = 11 * scale;
        int margin = Math.max(12, w / 12);
        wrap(w - margin * 2);
        if (rolled() > lines.size() * step) {
            at = lines.size() * step;
            since = 0;
        }
        boolean rolling = since != 0;
        double rolled = rolled();
        // the line being read sits a third of the way down, marked at the side
        int read = h / 3;
        for (int i = 0; i < lines.size(); i++) {
            int y = read + i * step - (int) Math.round(rolled);
            if (y > -step && y < h) {
                ui.big(g, lines.get(i), margin, y, scale, y < read - step ? 0xFF70767F : OsUi.WHITE);
            }
        }
        ui.icon(g, Icon.PLAY, margin - 12, read + (9 * scale - 10) / 2.0F, 10, os.accent());

        boolean full = os.isFull(this);
        if (full && os.pointerIdle()) {
            return;
        }
        int bw = Math.min(w - 8, 260);
        int x = (w - bw) / 2;
        int y = h - 24;
        ui.round(g, x, y, bw, 20, 6, 0xE0242A34);
        iconButton(g, x + 3, y + 2, 16, rolling ? Icon.PAUSE : Icon.PLAY, true, () -> roll(!rolling));
        iconButton(g, x + 22, y + 2, 16, Icon.PREVIOUS, false, () -> go(0));
        ui.text(g, "Speed", x + 44, y + 6, ComputerOS.C_DIM);
        slider(g, x + 76, y + 4, bw - 180, speed, v -> speed(Math.max(0.05, v)));
        button(g, x + bw - 96, y + 3, 24, 14, "A-", false, () -> size(size - 1));
        button(g, x + bw - 69, y + 3, 24, 14, "A+", false, () -> size(size + 1));
        iconButton(g, x + bw - 40, y + 2, 16, Icon.PAGE, false, () -> script = "");
        iconButton(g, x + bw - 20, y + 2, 16, full ? Icon.RESTORE : Icon.FULL, false, () -> os.toggleFull(this));
    }

    private void choose(GuiGraphics g, int w, int h) {
        ui.centred(g, "Pick a note to roll", w / 2, 14, ComputerOS.C_TEXT);
        int y = 32;
        for (ComputerOS.OsFile f : os.files) {
            if (f.kind().equals("text") && y < h - 16) {
                if (over(w / 2 - 90, y, 180, 16)) {
                    ui.round(g, w / 2.0F - 90, y, 180, 16, 4, ComputerOS.C_KEY);
                }
                ui.icon(g, Icon.PAGE, w / 2.0F - 86, y + 2, 12, OsUi.WHITE);
                ui.text(g, f.name(), w / 2 - 68, y + 4, 150, ComputerOS.C_TEXT);
                hit(w / 2 - 90, y, 180, 16, () -> load(f.name(), f.data()));
                y += 18;
            }
        }
        if (y == 32) {
            ui.centred(g, "Write one in Notes first.", w / 2, 36, ComputerOS.C_DIM);
        }
    }

    @Override
    void scroll(double amount) {
        go(Math.max(0, Math.min(lines.size() * 11.0 * SIZES[size], rolled() - Math.signum(amount) * 8 * SIZES[size])));
    }

    @Override
    void keyDown(int key, int mods) {
        if (script.isEmpty()) {
            return;
        }
        switch (key) {
            case GLFW.GLFW_KEY_SPACE -> roll(since == 0);
            case GLFW.GLFW_KEY_HOME -> go(0);
            case GLFW.GLFW_KEY_UP -> speed(Math.min(1, speed + 0.05));
            case GLFW.GLFW_KEY_DOWN -> speed(Math.max(0.05, speed - 0.05));
            default -> {
            }
        }
    }

    /** How far it has rolled by now. */
    private double rolled() {
        return since == 0 ? at : at + (System.currentTimeMillis() - since) / 1000.0 * speed * 5 * 11 * SIZES[size];
    }

    /** Goes on from here, before anything that decides how fast it rolls changes. */
    private void settle() {
        at = rolled();
        since = since == 0 ? 0 : System.currentTimeMillis();
    }

    private void roll(boolean on) {
        settle();
        since = on ? System.currentTimeMillis() : 0;
    }

    private void go(double to) {
        settle();
        at = to;
    }

    private void speed(double to) {
        settle();
        speed = to;
    }

    private void size(int to) {
        settle();
        size = ComputerOS.clamp(to, 0, SIZES.length - 1);
    }

    @Override
    void save(JsonObject to) {
        to.addProperty("script", script);
        to.addProperty("text", text);
        to.addProperty("size", size);
        to.addProperty("speed", speed);
        to.addProperty("at", at);
        to.addProperty("since", since);
    }

    @Override
    void load(JsonObject from, long shift) {
        script = from.get("script").getAsString();
        text = from.get("text").getAsString();
        size = ComputerOS.clamp(from.get("size").getAsInt(), 0, SIZES.length - 1);
        speed = Math.max(0.05, Math.min(1, from.get("speed").getAsDouble()));
        at = Math.max(0, Math.min(1.0E7, from.get("at").getAsDouble()));
        since = from.get("since").getAsLong();
        if (since != 0) {
            since += shift;
        }
    }
}
