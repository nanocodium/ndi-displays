package dev.nano.ndidisplays.client.computer;

import dev.nano.ndidisplays.client.computer.OsUi.Icon;
import com.google.gson.JsonObject;
import net.minecraft.client.gui.GuiGraphics;
import org.lwjgl.glfw.GLFW;

import java.util.List;

/** The drive: everything saved on this computer, opened by the app that made it. */
class FilesApp extends OsApp {

    private static final String[] PLACES = {"Everything", "Notes", "Pictures"};
    private static final int ROW = 18;

    private int place;
    private int scroll;
    private ComputerOS.OsFile chosen;
    private long chosenAt;
    /** Being renamed. */
    private ComputerOS.OsFile renaming;
    private final OsField name = new OsField("", this::rename);

    FilesApp(ComputerOS os) {
        super(os);
    }

    @Override
    String title() {
        return "Files";
    }

    @Override
    int preferredW() {
        return 340;
    }

    @Override
    int preferredH() {
        return 200;
    }

    private List<ComputerOS.OsFile> shown() {
        return os.files.stream().filter(f -> place == 0 || f.kind().equals(place == 1 ? "text" : "image")).toList();
    }

    @Override
    void render(GuiGraphics g, int w, int h) {
        g.fill(0, 0, 84, h, ComputerOS.C_SIDE);
        Icon[] icons = {Icon.FILES, Icon.PAGE, Icon.PICTURE};
        for (int i = 0; i < PLACES.length; i++) {
            int y = 6 + i * 20;
            if (place == i || over(4, y, 76, 18)) {
                ui.round(g, 4, y, 76, 18, 4, place == i ? os.accent() : ComputerOS.C_KEY);
            }
            ui.icon(g, icons[i], 8, y + 3, 12, OsUi.WHITE);
            ui.text(g, PLACES[i], 24, y + 5, ComputerOS.C_TEXT);
            int to = i;
            hit(4, y, 76, 18, () -> {
                place = to;
                scroll = 0;
            });
        }

        List<ComputerOS.OsFile> files = shown();
        boolean any = chosen != null && os.files.contains(chosen);
        int bottom = any ? h - 20 : h;
        if (files.isEmpty()) {
            ui.text(g, "Nothing here yet. Notes, Paint and Images save here.", 94, 12, w - 100, ComputerOS.C_DIM);
        }
        ui.clip(g, 84, 0, w - 84, bottom);
        scroll = scrollbar(g, w - 5, 2, bottom - 4, files.size() * ROW + 4, scroll);
        for (int i = 0; i < files.size(); i++) {
            ComputerOS.OsFile f = files.get(i);
            int y = 4 + i * ROW - scroll;
            if (y < -ROW || y >= bottom) {
                continue;
            }
            boolean mine = f == chosen;
            if (mine || over(88, y, w - 96, ROW - 2)) {
                ui.round(g, 88, y, w - 96, ROW - 2, 4, mine ? ComputerOS.C_HOT : ComputerOS.C_KEY);
            }
            ui.icon(g, f.icon(), 92, y + 2, 12, OsUi.WHITE);
            if (f == renaming) {
                field(g, name, 108, y + 1, w - 124, "");
                continue;
            }
            ui.text(g, f.name(), 110, y + 4, w - 180, ComputerOS.C_TEXT);
            String kind = f.kind().equals("image") ? "Picture" : "Note";
            ui.text(g, kind, w - 14 - ui.font.width(kind), y + 4, ComputerOS.C_DIM);
            if (y + ROW > 0 && y < bottom - 4) {
                hit(88, Math.max(0, y), w - 96, ROW - 2, () -> choose(f));
            }
        }
        ui.unclip(g);
        if (any) {
            g.fill(84, bottom, w, h, ComputerOS.C_BAR);
            int x = button(g, 90, bottom + 3, "Open", true, () -> os.openFile(chosen));
            x = button(g, x, bottom + 3, "Rename", false, this::startRename);
            if (chosen.kind().equals("text")) {
                x = button(g, x, bottom + 3, "Prompter", false, () ->
                        ((PrompterApp) os.open(ComputerOS.AppKind.PROMPTER)).load(chosen.name(), chosen.data()));
            } else {
                x = button(g, x, bottom + 3, "As wallpaper", false, () -> {
                    os.wallpaperUrl = chosen.data();
                    os.wallpaper = -1;
                    os.saveState();
                });
            }
            button(g, x, bottom + 3, "Delete", false, this::delete);
        }
    }

    private void choose(ComputerOS.OsFile f) {
        long now = System.currentTimeMillis();
        if (f == chosen && now - chosenAt < 400) {
            os.openFile(f);
        }
        chosen = f;
        chosenAt = now;
        renaming = null;
    }

    private void startRename() {
        renaming = chosen;
        name.set(chosen.name());
        name.selectAll();
        focus = name;
    }

    private void rename() {
        String to = name.get().trim();
        int at = os.files.indexOf(renaming);
        if (at >= 0 && !to.isEmpty() && os.files.stream().noneMatch(f -> f != renaming && f.name().equals(to))) {
            chosen = new ComputerOS.OsFile(to, renaming.kind(), renaming.data());
            os.files.set(at, chosen);
            os.saveState();
        }
        renaming = null;
        focus = null;
    }

    /** Asks first: there is no bin to take it back from. */
    private void delete() {
        ComputerOS.OsFile f = chosen;
        os.menu("Delete " + ui.fit(f.name(), 120) + " for good", (Runnable) () -> {
            os.files.remove(f);
            os.saveState();
            chosen = null;
        }, "Keep it", (Runnable) () -> {
        });
    }

    @Override
    void mouseDown(int x, int y, int button) {
        chosen = null;
        renaming = null;
    }

    @Override
    void keyDown(int key, int mods) {
        if (focus != null) {
            super.keyDown(key, mods);
        } else if (chosen != null && key == GLFW.GLFW_KEY_DELETE) {
            delete();
        } else if (chosen != null && (key == GLFW.GLFW_KEY_ENTER || key == GLFW.GLFW_KEY_KP_ENTER)) {
            os.openFile(chosen);
        }
    }

    @Override
    void scroll(double amount) {
        scroll -= (int) Math.signum(amount) * ROW;
    }

    @Override
    OsField[] fields() {
        return new OsField[]{name};
    }

    @Override
    void save(JsonObject to) {
        to.addProperty("place", place);
        to.addProperty("scroll", scroll);
        to.addProperty("chosen", chosen == null ? "" : chosen.name());
        to.addProperty("renaming", renaming == null ? "" : renaming.name());
    }

    @Override
    void load(JsonObject from, long shift) {
        place = ComputerOS.clamp(from.get("place").getAsInt(), 0, PLACES.length - 1);
        scroll = from.get("scroll").getAsInt();
        chosen = file(from.get("chosen").getAsString());
        renaming = file(from.get("renaming").getAsString());
    }

    private ComputerOS.OsFile file(String called) {
        return os.files.stream().filter(f -> f.name().equals(called)).findFirst().orElse(null);
    }
}
