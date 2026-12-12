package com.rackworks.client.computing.ui;

import net.minecraft.client.gui.GuiGraphics;

public final class Gfx {
    public final GuiGraphics g = null;

    public native void fill(int x0, int y0, int x1, int y1, int argb);

    public native void centred(String text, int cx, int y, int argb);
}
