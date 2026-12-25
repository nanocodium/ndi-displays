package dev.nano.ndidisplays.client.computer;

import dev.nano.ndidisplays.client.computer.OsUi.Icon;
import com.google.gson.JsonObject;
import net.minecraft.client.gui.GuiGraphics;
import org.lwjgl.glfw.GLFW;

/**
 * The music player. The library is the game's own record collection, played positionally at the
 * computer block through the sound engine — the machine is the speaker, and everyone near it in
 * the world hears the same song, like a jukebox that grew a UI.
 */
class MusicApp extends OsApp {

    private static final int ROW = 18;
    private static final int[] COVERS = {0xFFE0468C, 0xFF2F7DF6, 0xFFE5642B, 0xFF22A06B, 0xFF8B5CF6, 0xFFC99A12, 0xFF1497A8};

    private int scroll;
    private int at;

    MusicApp(ComputerOS os) {
        super(os);
    }

    @Override
    String title() {
        return "Music";
    }

    @Override
    int preferredW() {
        return 280;
    }

    @Override
    int preferredH() {
        return 220;
    }

    private static String[] words(int i) {
        return ((String) ComputerOS.DISCS[i][0]).split(" — ", 2);
    }

    private void cover(GuiGraphics g, int i, int x, int y, int size) {
        ui.round(g, x, y, size, size, size / 6.0F, COVERS[i % COVERS.length]);
        float d = size * 0.7F;
        ui.round(g, x + (size - d) / 2, y + (size - d) / 2, d, d, d / 2, 0xFF15171C);
        ui.round(g, x + size * 0.38F, y + size * 0.38F, size * 0.24F, size * 0.24F, size, ComputerOS.lighter(COVERS[i % COVERS.length]));
    }

    private void play(int i) {
        at = Math.floorMod(i, ComputerOS.DISCS.length);
        os.playDisc(at);
    }

    @Override
    void render(GuiGraphics g, int w, int h) {
        boolean playing = os.nowPlayingIdx >= 0 && os.discPlaying();
        int bar = h - 42;
        ui.clip(g, 0, 0, w, bar);
        scroll = scrollbar(g, w - 5, 2, bar - 4, ComputerOS.DISCS.length * ROW + 4, scroll);
        for (int i = 0; i < ComputerOS.DISCS.length; i++) {
            int y = 4 + i * ROW - scroll;
            if (y < -ROW || y >= bar) {
                continue;
            }
            boolean mine = playing && i == os.nowPlayingIdx;
            if (mine || over(4, y, w - 14, ROW - 1) && my < bar) {
                ui.round(g, 4, y, w - 14, ROW - 1, 4, ComputerOS.C_KEY);
            }
            cover(g, i, 8, y + 2, 13);
            ui.text(g, words(i)[1], 28, y + 4, mine ? ComputerOS.lighter(os.accent()) : ComputerOS.C_TEXT);
            ui.text(g, words(i)[0], w - 18 - ui.font.width(words(i)[0]), y + 4, ComputerOS.C_DIM);
            int n = i;
            if (y < bar - 4 && y + ROW > 0) {
                hit(4, Math.max(0, y), w - 14, ROW - 1, () -> play(n));
            }
        }
        ui.unclip(g);

        g.fill(0, bar, w, h, ComputerOS.C_BAR);
        g.fill(0, bar, w, bar + 1, ComputerOS.C_EDGE);
        cover(g, at, 6, bar + 6, 30);
        ui.text(g, words(at)[1], 44, bar + 11, w - 120, ComputerOS.C_TEXT);
        ui.text(g, playing ? words(at)[0] : "Not playing", 44, bar + 23, w - 120, ComputerOS.C_DIM);
        iconButton(g, w - 70, bar + 12, 18, Icon.PREVIOUS, false, () -> play(at - 1));
        iconButton(g, w - 48, bar + 10, 22, playing ? Icon.STOP : Icon.PLAY, true, () -> {
            if (playing) {
                os.stopDisc();
            } else {
                play(at);
            }
        });
        iconButton(g, w - 22, bar + 12, 18, Icon.NEXT, false, () -> play(at + 1));
    }

    @Override
    void keyDown(int key, int mods) {
        if (key == GLFW.GLFW_KEY_SPACE) {
            if (os.discPlaying()) {
                os.stopDisc();
            } else {
                play(at);
            }
        }
    }

    /** Closing the player stops the record, like quitting a real music app. */
    @Override
    void onClose() {
        os.stopDisc();
    }

    @Override
    void scroll(double amount) {
        scroll -= (int) Math.signum(amount) * ROW;
    }

    @Override
    void save(JsonObject to) {
        to.addProperty("scroll", scroll);
        to.addProperty("at", at);
    }

    @Override
    void load(JsonObject from, long shift) {
        scroll = from.get("scroll").getAsInt();
        at = ComputerOS.clamp(from.get("at").getAsInt(), 0, ComputerOS.DISCS.length - 1);
    }
}
