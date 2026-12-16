package com.rackworks.api;

import com.rackworks.gear.GearSpec;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.Block;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.RegistryObject;

public final class AddonGear {
    public static native RegistryObject<Block> register(DeferredRegister<Block> blocks, DeferredRegister<Item> items, GearSpec spec);
}
