package com.rackworks.client;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.world.level.block.entity.BlockEntity;

public class CableRenderer {
    public static native void draw(BlockEntity be, PoseStack pose, MultiBufferSource buffers);
}
