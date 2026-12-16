package dev.nano.ndidisplays.client.render;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import dev.nano.ndidisplays.activecam.ActiveCamPose;
import dev.nano.ndidisplays.client.ActiveCamClientState;
import dev.nano.ndidisplays.client.ActiveCamPilotMode;
import dev.nano.ndidisplays.client.CameraFeedManager;
import dev.nano.ndidisplays.entity.ActiveCamGondolaEntity;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;

public class ActiveCamGondolaRenderer extends EntityRenderer<ActiveCamGondolaEntity> {

    private static final ResourceLocation TEXTURE = GearTexture.of("cable_cam");

    public ActiveCamGondolaRenderer(EntityRendererProvider.Context context) {
        super(context);
        this.shadowRadius = 0.25F;
    }

    @Override
    public void render(ActiveCamGondolaEntity entity, float yaw, float partialTick, PoseStack pose,
                       MultiBufferSource buffers, int packedLight) {
        if (CameraFeedManager.isCapturingActiveCam(entity.controllerPos())
                || ActiveCamPilotMode.isControlling(entity.controllerPos())) {
            return;
        }
        BlockPos ctrl = entity.controllerPos();
        ActiveCamPose cam = ActiveCamClientState.interpolated(ctrl, partialTick);
        if (cam == null) {
            cam = new ActiveCamPose(entity.position());
        }
        Vec3 entityPos = entity.getPosition(partialTick);
        pose.pushPose();
        pose.translate(cam.x - entityPos.x, cam.y - entityPos.y, cam.z - entityPos.z);

        ObjPartMesh mesh = ObjPartMesh.get("cable_cam", entityRenderDispatcher.distanceToSqr(entity));
        RenderType type = RenderType.entityCutoutNoCull(TEXTURE);
        mesh.draw(pose, buffers, type, packedLight, "frame"::equals);

        pose.pushPose();
        pose.mulPose(Axis.YP.rotationDegrees(-cam.pan));
        mesh.draw(pose, buffers, type, packedLight, "yoke"::equals);
        pose.mulPose(Axis.XP.rotationDegrees(-cam.tilt));
        pose.mulPose(Axis.ZP.rotationDegrees(cam.roll));
        mesh.draw(pose, buffers, type, packedLight, "head_camera"::equals);
        var snap = ActiveCamClientState.latest(ctrl);
        mesh.draw(pose, buffers, type, snap != null && snap.live() ? LightTexture.FULL_BRIGHT : packedLight, "head_tally"::equals);
        pose.popPose();
        pose.popPose();
        super.render(entity, yaw, partialTick, pose, buffers, packedLight);
    }

    @Override
    public ResourceLocation getTextureLocation(ActiveCamGondolaEntity entity) {
        return TEXTURE;
    }
}
