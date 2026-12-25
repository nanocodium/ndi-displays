package dev.nano.ndidisplays.client.computer;

import com.google.gson.JsonObject;
import net.minecraft.client.gui.GuiGraphics;
import org.lwjgl.glfw.GLFW;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;

/** A real text editor: marking, copy and paste, undo, and Save straight onto the computer's drive. */
class NotepadApp extends OsApp {

    private static final int LINE = 11;
    private static final int TOP = 24;

    private final OsField name = new OsField("note.txt", this::save);
    private final StringBuilder text = new StringBuilder();
    private final Deque<String> undo = new ArrayDeque<>();
    private int cursor;
    /** The other end of what is marked; the same as the cursor when nothing is. */
    private int anchor;
    private int scroll;
    private int sideways;
    private int viewW = 1;
    private int viewH = 1;
    private boolean follow;
    private boolean marking;
    private boolean changed;

    NotepadApp(ComputerOS os) {
        super(os);
    }

    @Override
    String title() {
        return "Notes: " + name.get() + (changed ? " •" : "");
    }

    @Override
    int preferredW() {
        return 340;
    }

    @Override
    int preferredH() {
        return 220;
    }

    void load(String file, String content) {
        name.set(file);
        text.setLength(0);
        text.append(content);
        cursor = 0;
        anchor = 0;
        scroll = 0;
        sideways = 0;
        changed = false;
        undo.clear();
        focus = null;
    }

    private void save() {
        String file = name.get().trim();
        if (file.isEmpty()) {
            file = "note.txt";
            name.set(file);
        }
        os.saveFile(file, "text", text.toString());
        changed = false;
        focus = null;
        os.notify("Saved to Files");
    }

    private void fresh() {
        String file = "note.txt";
        for (int i = 2; taken(file); i++) {
            file = "note " + i + ".txt";
        }
        load(file, "");
    }

    private boolean taken(String file) {
        return os.files.stream().anyMatch(f -> f.name().equals(file));
    }

    /** Where each line starts. */
    private List<Integer> starts() {
        List<Integer> all = new ArrayList<>(List.of(0));
        for (int i = 0; i < text.length(); i++) {
            if (text.charAt(i) == '\n') {
                all.add(i + 1);
            }
        }
        return all;
    }

    private int row(List<Integer> starts, int at) {
        int row = 0;
        while (row + 1 < starts.size() && starts.get(row + 1) <= at) {
            row++;
        }
        return row;
    }

    private String line(List<Integer> starts, int row) {
        return text.substring(starts.get(row), row + 1 < starts.size() ? starts.get(row + 1) - 1 : text.length());
    }

    @Override
    void render(GuiGraphics g, int w, int h) {
        viewW = w;
        viewH = h - TOP - 2;
        List<Integer> starts = starts();
        int row = row(starts, cursor);
        int cx = ui.font.width(text.substring(starts.get(row), cursor));
        if (follow) {
            follow = false;
            scroll = ComputerOS.clamp(scroll, (row + 1) * LINE - viewH, row * LINE);
            sideways = Math.max(0, ComputerOS.clamp(sideways, cx - w + 24, cx));
        }
        scroll = scrollbar(g, w - 5, TOP, viewH, starts.size() * LINE, scroll);
        int from = Math.min(cursor, anchor);
        int to = Math.max(cursor, anchor);
        ui.clip(g, 0, 21, w, h - 21);
        for (int i = scroll / LINE; i < starts.size() && i * LINE - scroll < viewH + LINE; i++) {
            int y = TOP + i * LINE - scroll;
            String line = line(starts, i);
            int at = starts.get(i);
            if (from < to && from <= at + line.length() && to > at) {
                int x0 = ui.font.width(line.substring(0, Math.max(0, from - at)));
                int x1 = to > at + line.length() ? ui.font.width(line) + 4 : ui.font.width(line.substring(0, to - at));
                g.fill(8 + x0 - sideways, y - 1, 8 + x1 - sideways, y + LINE - 1, os.accent() & 0xFFFFFF | 0x80000000);
            }
            ui.text(g, line, 8 - sideways, y, ComputerOS.C_TEXT);
        }
        if (focus == null && System.currentTimeMillis() % 1000 < 550) {
            int y = TOP + row * LINE - scroll;
            g.fill(8 + cx - sideways, y - 1, 9 + cx - sideways, y + 9, OsUi.WHITE);
        }
        ui.unclip(g);

        toolbar(g, w);
        field(g, name, 4, 3, Math.min(150, w - 110), "name");
        int x = button(g, w - 100, 3, "Save", changed, this::save);
        button(g, x, 3, "New", false, () -> {
            if (changed) {
                os.menu("Throw changes away", (Runnable) this::fresh, "Keep writing", (Runnable) () -> {
                });
            } else {
                fresh();
            }
        });
    }

    private int at(int x, int y) {
        List<Integer> starts = starts();
        int row = ComputerOS.clamp(Math.floorDiv(y - TOP + scroll, LINE), 0, starts.size() - 1);
        String line = line(starts, row);
        int col = line.length();
        for (int i = 0; i < line.length(); i++) {
            if (8 - sideways + (ui.font.width(line.substring(0, i)) + ui.font.width(line.substring(0, i + 1))) / 2 > x) {
                col = i;
                break;
            }
        }
        return starts.get(row) + col;
    }

    @Override
    void mouseDown(int x, int y, int button) {
        if (y > 21) {
            cursor = at(x, y);
            anchor = cursor;
            marking = true;
        }
    }

    @Override
    void mouseMove(int x, int y) {
        if (marking) {
            cursor = at(x, y);
            follow = true;
        }
    }

    @Override
    void mouseUp(int x, int y, int button) {
        marking = false;
    }

    @Override
    void scroll(double amount) {
        scroll -= (int) Math.signum(amount) * LINE * 3;
    }

    private void remember() {
        if (undo.isEmpty() || !undo.peek().contentEquals(text)) {
            undo.push(text.toString());
            if (undo.size() > 100) {
                undo.removeLast();
            }
        }
        changed = true;
    }

    /** Puts this where the cursor is, in place of what is marked. */
    private void insert(String what) {
        remember();
        int from = Math.min(cursor, anchor);
        text.replace(from, Math.max(cursor, anchor), what);
        cursor = from + what.length();
        anchor = cursor;
        follow = true;
    }

    private void go(int to, boolean mark) {
        cursor = ComputerOS.clamp(to, 0, text.length());
        if (!mark) {
            anchor = cursor;
        }
        follow = true;
    }

    private void goRow(int by, boolean mark) {
        List<Integer> starts = starts();
        int row = row(starts, cursor);
        int to = ComputerOS.clamp(row + by, 0, starts.size() - 1);
        go(starts.get(to) + Math.min(cursor - starts.get(row), line(starts, to).length()), mark);
    }

    @Override
    void keyDown(int key, int mods) {
        boolean ctrl = (mods & GLFW.GLFW_MOD_CONTROL) != 0;
        boolean shift = (mods & GLFW.GLFW_MOD_SHIFT) != 0;
        if (ctrl && key == GLFW.GLFW_KEY_S) {
            save();
            return;
        }
        if (focus != null) {
            super.keyDown(key, mods);
            return;
        }
        boolean marked = cursor != anchor;
        String chosen = text.substring(Math.min(cursor, anchor), Math.max(cursor, anchor));
        switch (key) {
            case GLFW.GLFW_KEY_ENTER, GLFW.GLFW_KEY_KP_ENTER -> insert("\n");
            case GLFW.GLFW_KEY_TAB -> insert("  ");
            case GLFW.GLFW_KEY_BACKSPACE -> {
                if (!marked && cursor > 0) {
                    anchor = cursor - 1;
                }
                insert("");
            }
            case GLFW.GLFW_KEY_DELETE -> {
                if (!marked && cursor < text.length()) {
                    anchor = cursor + 1;
                }
                insert("");
            }
            case GLFW.GLFW_KEY_LEFT -> go(marked && !shift ? Math.min(cursor, anchor) : cursor - 1, shift);
            case GLFW.GLFW_KEY_RIGHT -> go(marked && !shift ? Math.max(cursor, anchor) : cursor + 1, shift);
            case GLFW.GLFW_KEY_UP -> goRow(-1, shift);
            case GLFW.GLFW_KEY_DOWN -> goRow(1, shift);
            case GLFW.GLFW_KEY_PAGE_UP -> goRow(-viewH / LINE, shift);
            case GLFW.GLFW_KEY_PAGE_DOWN -> goRow(viewH / LINE, shift);
            case GLFW.GLFW_KEY_HOME -> {
                List<Integer> starts = starts();
                go(starts.get(row(starts, cursor)), shift);
            }
            case GLFW.GLFW_KEY_END -> {
                List<Integer> starts = starts();
                int row = row(starts, cursor);
                go(starts.get(row) + line(starts, row).length(), shift);
            }
            case GLFW.GLFW_KEY_A -> {
                if (ctrl) {
                    anchor = 0;
                    cursor = text.length();
                }
            }
            case GLFW.GLFW_KEY_C -> {
                if (ctrl && marked) {
                    os.mc.keyboardHandler.setClipboard(chosen);
                }
            }
            case GLFW.GLFW_KEY_X -> {
                if (ctrl && marked) {
                    os.mc.keyboardHandler.setClipboard(chosen);
                    insert("");
                }
            }
            case GLFW.GLFW_KEY_V -> {
                if (ctrl) {
                    insert(os.mc.keyboardHandler.getClipboard().replace("\r", "").replace("\t", "  "));
                }
            }
            case GLFW.GLFW_KEY_Z -> {
                if (ctrl && !undo.isEmpty()) {
                    text.setLength(0);
                    text.append(undo.pop());
                    go(Math.min(cursor, text.length()), false);
                }
            }
            default -> {
            }
        }
    }

    @Override
    void charTyped(char c) {
        if (focus != null) {
            super.charTyped(c);
        } else if (c >= ' ') {
            insert(String.valueOf(c));
        }
    }

    @Override
    OsField[] fields() {
        return new OsField[]{name};
    }

    @Override
    void save(JsonObject to) {
        to.addProperty("text", text.toString());
        to.addProperty("cursor", cursor);
        to.addProperty("anchor", anchor);
        to.addProperty("scroll", scroll);
        to.addProperty("sideways", sideways);
        to.addProperty("changed", changed);
    }

    @Override
    void load(JsonObject from, long shift) {
        text.setLength(0);
        text.append(from.get("text").getAsString());
        cursor = ComputerOS.clamp(from.get("cursor").getAsInt(), 0, text.length());
        anchor = ComputerOS.clamp(from.get("anchor").getAsInt(), 0, text.length());
        scroll = from.get("scroll").getAsInt();
        sideways = Math.max(0, from.get("sideways").getAsInt());
        changed = from.get("changed").getAsBoolean();
        follow = false;
    }
}
