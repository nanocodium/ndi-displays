package com.rackworks.signal;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;

import java.util.List;

public final class SignalWorld {
    public static native void changed(Level level);

    public static native void load(Level level, List<SignalNode> nodes);

    public static native void unload(Level level, List<SignalNode> nodes);

    public static native void unplugAndDrop(Level level, BlockPos pos, SignalNode node);
}
