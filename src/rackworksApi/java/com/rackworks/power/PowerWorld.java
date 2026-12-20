package com.rackworks.power;

import net.minecraft.world.level.Level;

public final class PowerWorld {
    public static native void track(GearHost host, Level level);

    public static native void untrack(GearHost host);

    public static native void rebindMovedHost(Level level, GearHost host);
}
