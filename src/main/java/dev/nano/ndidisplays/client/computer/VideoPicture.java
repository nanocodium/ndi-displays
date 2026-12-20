package dev.nano.ndidisplays.client.computer;

import net.minecraft.client.gui.GuiGraphics;

/** Puts a live picture on somebody else's desktop. */
public final class VideoPicture {

    private VideoPicture() {
    }

    /** The whole picture, as large as fits. */
    public static void fit(GuiGraphics g, int texture, float aspect, int x, int y, int w, int h) {
        OsUi.whole(g, texture, aspect, x, y, w, h);
    }
}
