package com.rackworks.common;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;

public final class LiftMoves {
    public static native boolean keepCables(Level level, BlockPos pos, BlockState now);
}
