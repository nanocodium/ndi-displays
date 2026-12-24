package dev.nano.ndidisplays.client.computer;

import net.minecraft.client.Minecraft;
import com.google.gson.JsonObject;
import net.minecraft.client.gui.GuiGraphics;
import org.lwjgl.glfw.GLFW;

/** One line of text being typed. */
final class OsField {

    private final StringBuilder text = new StringBuilder();
    private final Runnable enter;
    private int cursor;
    /** Everything is marked, as after clicking into a browser's address. */
    private boolean all;

    OsField(String text, Runnable enter) {
        this.enter = enter;
        set(text);
    }

    String get() {
        return text.toString();
    }

    void set(String value) {
        text.setLength(0);
        text.append(value);
        cursor = text.length();
        all = false;
    }

    void selectAll() {
        all = text.length() > 0;
    }

    void click(OsUi ui, int x) {
        all = false;
        cursor = text.length();
        for (int i = 0; i < text.length(); i++) {
            if (ui.font.width(text.substring(0, i + 1)) - ui.font.width(text.substring(i, i + 1)) / 2 > x) {
                cursor = i;
                break;
            }
        }
    }

    void key(int key, int mods) {
        boolean ctrl = (mods & GLFW.GLFW_MOD_CONTROL) != 0;
        switch (key) {
            case GLFW.GLFW_KEY_ENTER, GLFW.GLFW_KEY_KP_ENTER -> enter.run();
            case GLFW.GLFW_KEY_BACKSPACE -> {
                if (all) {
                    set("");
                } else if (cursor > 0) {
                    text.deleteCharAt(--cursor);
                }
            }
            case GLFW.GLFW_KEY_DELETE -> {
                if (all) {
                    set("");
                } else if (cursor < text.length()) {
                    text.deleteCharAt(cursor);
                }
            }
            case GLFW.GLFW_KEY_LEFT -> {
                cursor = all ? 0 : Math.max(0, cursor - 1);
                all = false;
            }
            case GLFW.GLFW_KEY_RIGHT -> {
                cursor = all ? text.length() : Math.min(text.length(), cursor + 1);
                all = false;
            }
            case GLFW.GLFW_KEY_HOME -> {
                cursor = 0;
                all = false;
            }
            case GLFW.GLFW_KEY_END -> {
                cursor = text.length();
                all = false;
            }
            case GLFW.GLFW_KEY_A -> {
                if (ctrl) {
                    selectAll();
                }
            }
            case GLFW.GLFW_KEY_C -> {
                if (ctrl) {
                    Minecraft.getInstance().keyboardHandler.setClipboard(get());
                }
            }
            case GLFW.GLFW_KEY_V -> {
                if (ctrl) {
                    for (char c : Minecraft.getInstance().keyboardHandler.getClipboard().toCharArray()) {
                        type(c);
                    }
                }
            }
            default -> {
            }
        }
    }

    void type(char c) {
        if (c >= ' ' && text.length() < 2000) {
            if (all) {
                set("");
            }
            text.insert(cursor++, c);
        }
    }

    void draw(GuiGraphics g, OsUi ui, int x, int y, int w, boolean typing, String hint) {
        if (text.isEmpty() && !typing) {
            ui.text(g, hint, x, y, w, ComputerOS.C_DIM);
            return;
        }
        int at = ui.font.width(text.substring(0, cursor));
        int shift = typing ? Math.max(0, at - w + 2) : 0;
        ui.clip(g, x - 1, y - 2, w + 2, 13);
        if (typing && all) {
            g.fill(x, y - 1, x + ui.font.width(get()), y + 9, 0x603080FF);
        }
        ui.text(g, get(), x - shift, y, ComputerOS.C_TEXT);
        if (typing && System.currentTimeMillis() % 1000 < 550) {
            g.fill(x + at - shift, y - 1, x + at - shift + 1, y + 9, OsUi.WHITE);
        }
        ui.unclip(g);
    }

    JsonObject save() {
        JsonObject o = new JsonObject();
        o.addProperty("text", text.toString());
        o.addProperty("at", cursor);
        o.addProperty("all", all);
        return o;
    }

    void load(JsonObject o) {
        set(o.get("text").getAsString());
        cursor = ComputerOS.clamp(o.get("at").getAsInt(), 0, text.length());
        all = o.get("all").getAsBoolean();
    }
}
