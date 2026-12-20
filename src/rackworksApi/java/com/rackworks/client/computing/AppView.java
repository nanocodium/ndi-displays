package com.rackworks.client.computing;

import com.rackworks.client.computing.ui.Gfx;
import com.rackworks.client.computing.ui.Widget;

public abstract class AppView {
    public int x;
    public int y;
    public int w;
    public int h;

    protected AppView(OsApp app, OsContext ctx) {
    }

    protected abstract void build();

    protected native <T extends Widget> T add(T widget);

    protected void draw(Gfx g, int mx, int my) {
    }
}
