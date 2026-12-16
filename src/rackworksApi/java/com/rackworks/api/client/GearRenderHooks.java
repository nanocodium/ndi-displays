package com.rackworks.api.client;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.world.level.block.entity.BlockEntity;

public final class GearRenderHooks {
    public interface Hook {
        boolean active(BlockEntity be);

        void render(BlockEntity be, PoseStack pose, MultiBufferSource buffers);
    }

    public static native void register(Hook hook);
}
