package dev.nano.ndidisplays.client.computer;

import dev.nano.ndidisplays.client.computer.OsUi.Icon;
import dev.nano.ndidisplays.client.ndi.NdiManager;
import dev.nano.ndidisplays.client.ndi.NdiStream;
import com.google.gson.JsonObject;
import net.minecraft.client.gui.GuiGraphics;

import java.util.List;

/**
 * The NDI monitor: any live source on the network, in a desktop window. A control-room computer
 * watching a camera feed — and since this desktop is itself an NDI source, the watched feed goes
 * back OUT over NDI inside the desktop frame. Confidence monitoring, inside the game.
 */
class NdiMonitorApp extends OsApp {

    private static final int SIDE = 112;

    private String source = "";
    private boolean list = true;
    private int scroll;

    NdiMonitorApp(ComputerOS os) {
        super(os);
    }

    @Override
    String title() {
        return source.isEmpty() ? "Monitor" : "Monitor: " + source;
    }

    @Override
    int preferredW() {
        return 400;
    }

    @Override
    int preferredH() {
        return 190;
    }

    @Override
    void render(GuiGraphics g, int w, int h) {
        boolean full = os.isFull(this);
        boolean side = list && !full;
        int x = side ? SIDE : 0;
        g.fill(x, 0, w, h, 0xFF000000);
        NdiStream stream = source.isEmpty() ? null : NdiManager.acquire(source);
        int texture = 0;
        if (stream != null) {
            stream.uploadIfNeeded();
            texture = stream.getTextureId();
        }
        if (texture != 0) {
            OsUi.whole(g, texture, stream.getVideoWidth() / (float) Math.max(1, stream.getVideoHeight()), x, 0, w - x, h);
        } else {
            ui.icon(g, Icon.AIR, (x + w) / 2.0F - 12, h / 2.0F - 20, 24, 0xFF4A5261);
            ui.centred(g, source.isEmpty() ? "Pick a source" : "No signal", (x + w) / 2, h / 2 + 10, ComputerOS.C_DIM);
        }
        if (full) {
            return;
        }
        if (side) {
            g.fill(0, 0, SIDE, h, ComputerOS.C_SIDE);
            List<String> names = NdiManager.getSourceNames();
            if (names.isEmpty()) {
                ui.text(g, "No sources found", 8, 8, ComputerOS.C_DIM);
            }
            scroll = scrollbar(g, SIDE - 4, 2, h - 4, names.size() * 18 + 6, scroll);
            for (int i = 0; i < names.size(); i++) {
                String name = names.get(i);
                int y = 4 + i * 18 - scroll;
                if (y < -18 || y >= h) {
                    continue;
                }
                boolean mine = name.equals(source);
                if (mine || over(3, y, SIDE - 9, 16)) {
                    ui.round(g, 3, y, SIDE - 9, 16, 4, mine ? os.accent() : ComputerOS.C_KEY);
                }
                // what it is called on its machine says more than the machine
                int open = name.indexOf('(');
                String label = open > 0 && name.endsWith(")") ? name.substring(open + 1, name.length() - 1) : name;
                ui.text(g, label, 8, y + 4, SIDE - 20, ComputerOS.C_TEXT);
                hit(3, y, SIDE - 9, 16, () -> source = name);
            }
        }
        if (over(x, 0, w - x, h) || texture == 0) {
            iconButton(g, x + 4, 4, 16, side ? Icon.LEFT : Icon.RIGHT, false, () -> list = !list);
            iconButton(g, w - 20, 4, 16, Icon.FULL, false, () -> os.toggleFull(this));
        }
    }

    @Override
    void scroll(double amount) {
        scroll -= (int) Math.signum(amount) * 18;
    }

    @Override
    void save(JsonObject to) {
        to.addProperty("source", source);
        to.addProperty("list", list);
        to.addProperty("scroll", scroll);
    }

    @Override
    void load(JsonObject from, long shift) {
        source = from.get("source").getAsString();
        list = from.get("list").getAsBoolean();
        scroll = from.get("scroll").getAsInt();
    }
}
