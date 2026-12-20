package dev.nano.ndidisplays.client.face;

import com.mojang.blaze3d.vertex.PoseStack;
import dev.nano.ndidisplays.block.ActiveCamControllerBlockEntity;
import dev.nano.ndidisplays.block.NdiRouterBlockEntity;
import dev.nano.ndidisplays.block.SwitcherBlockEntity;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;

/** Draws what the router, the vision switcher and the cable cam desk show; the blocks themselves are plain models. */
public final class ControlFaceRenderer<T extends BlockEntity> implements BlockEntityRenderer<T> {

    @Override
    public void render(T be, float partialTick, PoseStack pose, MultiBufferSource buffers, int light, int overlay) {
        if (be instanceof dev.nano.ndidisplays.compat.rackworks.VideoBlockEntity video && video.sockets() != null) {
            video.sockets().draw(pose, buffers);
        }
        if (!ControlFaces.near(be)) {
            return;
        }
        pose.pushPose();
        Face.turn(pose, be.getBlockState().getValue(BlockStateProperties.HORIZONTAL_FACING));
        if (be instanceof NdiRouterBlockEntity router) {
            ControlFaces.router(router, pose, buffers);
        } else if (be instanceof SwitcherBlockEntity switcher) {
            ControlFaces.switcher(switcher, pose, buffers);
        } else if (be instanceof ActiveCamControllerBlockEntity desk) {
            ControlFaces.desk(desk, partialTick, pose, buffers);
        }
        pose.popPose();
    }
}
