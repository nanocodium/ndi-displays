package dev.nano.ndidisplays.client.computer;

import dev.nano.ndidisplays.client.computer.OsUi.Icon;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import net.minecraft.client.gui.GuiGraphics;

import java.util.ArrayList;
import java.util.List;
import java.util.function.DoubleConsumer;

/**
 * One application on the computer. Renders into its window's client area (origin 0,0, given
 * size) and receives input in the same coordinates. Everything here is native Minecraft GUI
 * code — an app is just a widget that lives on a virtual desktop instead of a real screen.
 *
 * Controls are drawn and made clickable in one call from {@link #render}, so what can be pressed
 * is always exactly what is on the screen, whatever size the window has.
 */
abstract class OsApp {

    private record Hit(int x, int y, int w, int h, Runnable press) {
        boolean has(int px, int py) {
            return px >= x && px < x + w && py >= y && py < y + h;
        }
    }

    protected final ComputerOS os;
    protected final OsUi ui;

    /** The pointer inside this window; far outside while it is over something else. */
    protected int mx = -1000;
    protected int my = -1000;
    /** Receives the keys. */
    protected OsField focus;

    private final List<Hit> hits = new ArrayList<>();
    private DoubleConsumer held;
    private int heldX;
    private int heldW;

    OsApp(ComputerOS os) {
        this.os = os;
        this.ui = os.ui;
    }

    abstract String title();

    int preferredW() {
        return 240;
    }

    int preferredH() {
        return 160;
    }

    abstract void render(GuiGraphics g, int w, int h);

    /** A press no control took. */
    void mouseDown(int x, int y, int button) {
    }

    void mouseUp(int x, int y, int button) {
    }

    void mouseMove(int x, int y) {
    }

    void scroll(double amount) {
    }

    void keyDown(int key, int mods) {
        if (focus != null) {
            focus.key(key, mods);
        }
    }

    void charTyped(char c) {
        if (focus != null) {
            focus.type(c);
        }
    }

    void onClose() {
    }

    // ------------------------------------------------------------------ called by the window

    final void draw(GuiGraphics g, int w, int h, int mouseX, int mouseY) {
        mx = mouseX;
        my = mouseY;
        hits.clear();
        render(g, w, h);
    }

    final void press(int x, int y, int button) {
        for (int i = hits.size() - 1; i >= 0; i--) {
            if (hits.get(i).has(x, y)) {
                hits.get(i).press.run();
                if (held != null) {
                    drag(x);
                }
                return;
            }
        }
        focus = null;
        mouseDown(x, y, button);
    }

    final void move(int x, int y) {
        if (held != null) {
            drag(x);
        } else {
            mouseMove(x, y);
        }
    }

    final void release(int x, int y, int button) {
        if (held != null) {
            held = null;
            os.saveState();
        } else {
            mouseUp(x, y, button);
        }
    }

    private void drag(int x) {
        held.accept(Math.max(0, Math.min(1, (x - heldX) / (double) Math.max(1, heldW))));
    }

    // ------------------------------------------------------------------ controls

    protected final boolean over(int x, int y, int w, int h) {
        return mx >= x && mx < x + w && my >= y && my < y + h;
    }

    protected final void hit(int x, int y, int w, int h, Runnable press) {
        hits.add(new Hit(x, y, w, h, press));
    }

    /** A button as wide as its word; returns where the next one can start. */
    protected final int button(GuiGraphics g, int x, int y, String label, boolean main, Runnable press) {
        int w = ui.font.width(label) + 12;
        button(g, x, y, w, 14, label, main, press);
        return x + w + 4;
    }

    protected final void button(GuiGraphics g, int x, int y, int w, int h, String label, boolean main, Runnable press) {
        boolean hot = over(x, y, w, h);
        ui.round(g, x, y, w, h, 3.5F, main ? hot ? ComputerOS.lighter(os.accent()) : os.accent()
                : hot ? ComputerOS.C_HOT : ComputerOS.C_KEY);
        ui.centred(g, ui.fit(label, w - 4), x + w / 2, y + (h - 8) / 2, ComputerOS.C_TEXT);
        hit(x, y, w, h, press);
    }

    protected final void iconButton(GuiGraphics g, int x, int y, int size, Icon icon, boolean on, Runnable press) {
        if (on || over(x, y, size, size)) {
            ui.round(g, x, y, size, size, 3.5F, on ? os.accent() : ComputerOS.C_HOT);
        }
        ui.icon(g, icon, x + size * 0.2F, y + size * 0.2F, size * 0.6F, ComputerOS.C_TEXT);
        hit(x, y, size, size, press);
    }

    protected final void toggle(GuiGraphics g, int x, int y, boolean on, Runnable press) {
        ui.round(g, x, y, 22, 12, 6, on ? os.accent() : ComputerOS.C_HOT);
        ui.round(g, x + (on ? 12 : 2), y + 2, 8, 8, 4, OsUi.WHITE);
        hit(x, y, 22, 12, press);
    }

    protected final void slider(GuiGraphics g, int x, int y, int w, double value, DoubleConsumer changed) {
        int at = x + (int) Math.round(value * w);
        ui.round(g, x, y + 4, w, 3, 1.5F, ComputerOS.C_HOT);
        ui.round(g, x, y + 4, at - x, 3, 1.5F, os.accent());
        ui.round(g, at - 4, y + 1.5F, 8, 8, 4, OsUi.WHITE);
        hit(x - 4, y, w + 8, 12, () -> {
            heldX = x;
            heldW = w;
            held = changed;
        });
    }

    protected final void field(GuiGraphics g, OsField field, int x, int y, int w, String hint) {
        boolean typing = focus == field;
        ui.framed(g, x, y, w, 14, 3.5F, ComputerOS.C_FIELD, typing ? os.accent() : ComputerOS.C_EDGE);
        field.draw(g, ui, x + 5, y + 3, w - 10, typing, hint);
        hit(x, y, w, 14, () -> {
            focus = field;
            field.click(ui, mx - x - 5);
        });
    }

    /** Shows how far down a list of that height is; returns the offset, brought into range. */
    protected final int scrollbar(GuiGraphics g, int x, int y, int h, int content, int offset) {
        int most = Math.max(0, content - h);
        offset = ComputerOS.clamp(offset, 0, most);
        if (most > 0) {
            int size = Math.max(10, h * h / content);
            ui.round(g, x, y + (h - size) * offset / most, 3, size, 1.5F, 0x60FFFFFF);
        }
        return offset;
    }

    protected final void toolbar(GuiGraphics g, int w) {
        g.fill(0, 0, w, 20, ComputerOS.C_BAR);
        g.fill(0, 20, w, 21, ComputerOS.C_EDGE);
    }

    // ------------------------------------------------------------------ shared with other players

    /** Everything that can be typed into, always in the same order. */
    OsField[] fields() {
        return new OsField[0];
    }

    /** What another player's game needs to show the same. Times as {@code System.currentTimeMillis()}. */
    void save(JsonObject to) {
    }

    /** @param shift what to add to a time in it to have it on this computer's clock */
    void load(JsonObject from, long shift) {
    }

    final JsonObject saveAll() {
        JsonObject o = new JsonObject();
        JsonArray typed = new JsonArray();
        int at = -1;
        OsField[] fields = fields();
        for (int i = 0; i < fields.length; i++) {
            typed.add(fields[i].save());
            if (focus == fields[i]) {
                at = i;
            }
        }
        o.add("fields", typed);
        o.addProperty("focus", at);
        save(o);
        return o;
    }

    final void loadAll(JsonObject o, long shift) {
        OsField[] fields = fields();
        JsonArray typed = o.getAsJsonArray("fields");
        for (int i = 0; i < Math.min(fields.length, typed.size()); i++) {
            fields[i].load(typed.get(i).getAsJsonObject());
        }
        int at = o.get("focus").getAsInt();
        focus = at >= 0 && at < fields.length ? fields[at] : null;
        load(o, shift);
    }
}
