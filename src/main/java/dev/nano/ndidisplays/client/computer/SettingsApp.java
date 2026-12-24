package dev.nano.ndidisplays.client.computer;

import dev.nano.ndidisplays.block.ComputerBlockEntity;
import dev.nano.ndidisplays.client.computer.OsUi.Icon;
import dev.nano.ndidisplays.net.NetworkHandler;
import dev.nano.ndidisplays.net.UpdateComputerConfigPacket;
import com.google.gson.JsonObject;
import net.minecraft.client.gui.GuiGraphics;

/**
 * Settings: the desktop's look, kept on its drive, and the machine itself. The machine's name,
 * resolution, frame rate, NDI and lock belong to the block, so the server has the last word.
 */
class SettingsApp extends OsApp {

    private static final String[] PAGES = {"Look", "This computer", "About"};
    private static final Icon[] PAGE_ICONS = {Icon.PICTURE, Icon.GEAR, Icon.PAGE};
    private static final int[] RATES = {15, 24, 30, 60};

    private int page;
    private final OsField name = new OsField("", this::rename);

    SettingsApp(ComputerOS os) {
        super(os);
        name.set(os.machine == null ? "" : os.machine.getName());
    }

    @Override
    String title() {
        return "Settings";
    }

    @Override
    int preferredW() {
        return 380;
    }

    @Override
    int preferredH() {
        return 220;
    }

    @Override
    void render(GuiGraphics g, int w, int h) {
        g.fill(0, 0, 96, h, ComputerOS.C_SIDE);
        for (int i = 0; i < PAGES.length; i++) {
            int y = 6 + i * 20;
            if (page == i || over(4, y, 88, 18)) {
                ui.round(g, 4, y, 88, 18, 4, page == i ? os.accent() : ComputerOS.C_KEY);
            }
            ui.icon(g, PAGE_ICONS[i], 9, y + 4, 10, OsUi.WHITE);
            ui.text(g, PAGES[i], 24, y + 5, ComputerOS.C_TEXT);
            int to = i;
            hit(4, y, 88, 18, () -> page = to);
        }
        switch (page) {
            case 0 -> look(g, 106, w - 116);
            case 1 -> machine(g, 106, w - 116);
            default -> about(g, 106);
        }
    }

    private void look(GuiGraphics g, int x, int w) {
        ui.text(g, "Wallpaper", x, 8, ComputerOS.C_DIM);
        int first = os.wallpaperUrl.isEmpty() ? 0 : -1;
        int tw = (w - 12) / 4;
        int th = tw * 9 / 16;
        for (int i = first; i < ComputerOS.WALLPAPERS.length; i++) {
            int n = i - first;
            int tx = x + n % 4 * (tw + 4);
            int ty = 20 + n / 4 * (th + 6);
            boolean used = i < 0 ? os.wallpaper < 0 : os.wallpaper >= 0 && os.wallpaper % ComputerOS.WALLPAPERS.length == i;
            g.fill(tx - 2, ty - 2, tx + tw + 2, ty + th + 2,
                    used ? os.accent() : over(tx, ty, tw, th) ? ComputerOS.C_HOT : ComputerOS.C_WIN);
            os.wallpaper(g, i, tx, ty, tw, th);
            int to = i;
            hit(tx, ty, tw, th, () -> {
                os.wallpaper = to;
                os.saveState();
            });
        }
        int y = 20 + 2 * (th + 6) + 6;
        ui.text(g, "Colour", x, y + 4, ComputerOS.C_DIM);
        for (int i = 0; i < ComputerOS.ACCENTS.length; i++) {
            int cx = x + 60 + i * 20;
            if (ComputerOS.ACCENTS[i] == os.accent()) {
                ui.round(g, cx - 2, y - 2, 18, 18, 9, OsUi.WHITE);
                ui.round(g, cx - 1, y - 1, 16, 16, 8, ComputerOS.C_WIN);
            }
            ui.round(g, cx, y, 14, 14, 7, ComputerOS.ACCENTS[i]);
            int to = i;
            hit(cx - 2, y - 2, 18, 18, () -> {
                os.accent = to;
                os.saveState();
            });
        }
        y += 24;
        ui.text(g, "24-hour clock", x, y + 2, ComputerOS.C_DIM);
        toggle(g, x + w - 24, y, os.clock24, () -> {
            os.clock24 = !os.clock24;
            os.saveState();
        });
    }

    private void machine(GuiGraphics g, int x, int w) {
        ComputerBlockEntity pc = os.machine;
        if (pc == null) {
            return;
        }
        ui.text(g, "Name", x, 12, ComputerOS.C_DIM);
        field(g, name, x + 70, 8, w - 122, "Computer name");
        button(g, x + w - 48, 8, 48, 14, "Rename", !name.get().trim().equals(pc.getName()), this::rename);

        ui.text(g, "Screen", x, 34, ComputerOS.C_DIM);
        int each = (w - 70 - 8) / 3;
        for (int i = 0; i < ComputerBlockEntity.RES_H.length; i++) {
            int to = i;
            button(g, x + 70 + i * (each + 4), 30, each, 14, ComputerBlockEntity.RES_H[i] + "p", pc.getResolution() == i,
                    () -> send(pc.getName(), to, pc.getFps(), pc.isBroadcasting(), pc.isLocked()));
        }
        ui.text(g, "Frame rate", x, 56, ComputerOS.C_DIM);
        each = (w - 70 - 12) / 4;
        for (int i = 0; i < RATES.length; i++) {
            int to = RATES[i];
            button(g, x + 70 + i * (each + 4), 52, each, 14, String.valueOf(to), pc.getFps() == to,
                    () -> send(pc.getName(), pc.getResolution(), to, pc.isBroadcasting(), pc.isLocked()));
        }
        ui.text(g, "Send this screen over NDI", x, 78, ComputerOS.C_TEXT);
        toggle(g, x + w - 24, 76, pc.isBroadcasting(),
                () -> send(pc.getName(), pc.getResolution(), pc.getFps(), !pc.isBroadcasting(), pc.isLocked()));
        ui.text(g, "as " + pc.getEffectiveSourceName(), x, 89, w - 30, ComputerOS.C_DIM);
        ui.text(g, "Only its owner may use it", x, 108, ComputerOS.C_TEXT);
        toggle(g, x + w - 24, 106, pc.isLocked(),
                () -> send(pc.getName(), pc.getResolution(), pc.getFps(), pc.isBroadcasting(), !pc.isLocked()));
    }

    private void rename() {
        ComputerBlockEntity pc = os.machine;
        if (pc != null) {
            send(name.get().trim(), pc.getResolution(), pc.getFps(), pc.isBroadcasting(), pc.isLocked());
            focus = null;
        }
    }

    private void send(String name, int resolution, int fps, boolean broadcast, boolean locked) {
        NetworkHandler.CHANNEL.sendToServer(new UpdateComputerConfigPacket(
                os.machine.getBlockPos(), name, resolution, fps, broadcast, locked));
        os.machine.applyComputerConfig(name, resolution, fps, broadcast, locked);
    }

    private void about(GuiGraphics g, int x) {
        ui.icon(g, Icon.START, x, 10, 28, os.accent());
        ui.big(g, "Stage OS", x + 36, 12, 2, ComputerOS.C_TEXT);
        String[][] rows = {{"Computer", os.name}, {"Screen", os.machine == null ? "" : os.machine.getWidth() + " × " + os.machine.getHeight()},
                {"Files", String.valueOf(os.files.size())}, {"Keys", "Ctrl+Space start, F11 full screen, Ctrl+W close"}};
        for (int i = 0; i < rows.length; i++) {
            ui.text(g, rows[i][0], x, 50 + i * 14, ComputerOS.C_DIM);
            ui.text(g, rows[i][1], x + 54, 50 + i * 14, ComputerOS.C_TEXT);
        }
    }

    @Override
    OsField[] fields() {
        return new OsField[]{name};
    }

    @Override
    void save(JsonObject to) {
        to.addProperty("page", page);
    }

    @Override
    void load(JsonObject from, long shift) {
        page = ComputerOS.clamp(from.get("page").getAsInt(), 0, PAGES.length - 1);
    }
}
