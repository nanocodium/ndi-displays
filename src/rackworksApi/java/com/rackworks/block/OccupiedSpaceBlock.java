package com.rackworks.block;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;

public abstract class OccupiedSpaceBlock extends Block {
    protected OccupiedSpaceBlock(Properties properties) {
        super(properties);
    }

    public static native BlockPos mainPos(BlockState state, BlockPos pos);
}
