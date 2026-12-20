package com.rackworks.api;

import com.rackworks.power.GearHost;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;

public final class AddonHosts {
    public interface Provider {
        GearHost host(BlockEntity be);
    }

    public static native void register(BlockEntityType<?> type, Provider provider);

    public static native GearHost host(BlockEntity be);
}
