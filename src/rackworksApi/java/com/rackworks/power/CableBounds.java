package com.rackworks.power;

import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.AABB;

public final class CableBounds {
    public static native AABB around(BlockPos pos, PortLinks... links);
}
