package dev.nano.ndidisplays.client.render;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import dev.nano.ndidisplays.NdiDisplays;
import dev.nano.ndidisplays.client.CameraFeedManager;
import dev.nano.ndidisplays.client.DronePilotMode;
import dev.nano.ndidisplays.entity.DroneEntity;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;

import java.util.Map;
import java.util.WeakHashMap;

/**
 * Compact cine quadcopter: graphite body, four arms, spinning rotors, and a
 * gimballed lens that matches the NDI / FPV pose.
 */
public class DroneRenderer extends EntityRenderer<DroneEntity> {

    private static final ResourceLocation TEXTURE =
            new ResourceLocation(NdiDisplays.MODID, "textures/entity/camera_parts.png");
    private static final ResourceLocation DRONE_ATLAS =
            GearTexture.of("drone");

    private static final int BODY = 0;
    private static final int BLACK = 2;
    private static final int LENS = 3;
    private static final int TALLY = 4;
    private static final int SILVER = 6;
    private static final int GRIP = 7;
    private static final int ORANGE = 14;
    private static final int PTZ_GLOSS = 22;
    private static final int PTZ_RING = 19;

    /** Per-drone [lastTickTime, accumulatedSpinDeg] for smooth rotor spool-up and coast-down. */
    private final Map<DroneEntity, float[]> rotorPhase = new WeakHashMap<>();

    public DroneRenderer(EntityRendererProvider.Context context) {
        super(context);
        this.shadowRadius = 0.35F;
    }

    @Override
    public void render(DroneEntity drone, float yaw, float partialTick, PoseStack pose,
                       MultiBufferSource buffers, int packedLight) {
        if (CameraFeedManager.isCapturingDrone(drone)
                || (!CameraFeedManager.isCapturing() && DronePilotMode.ridden() == drone)) {
            return;
        }
        super.render(drone, yaw, partialTick, pose, buffers, packedLight);
        float heading = drone.heading(partialTick);
        float pitch = drone.gimbalPitch(partialTick);
        float bodyPitch = drone.bodyPitch(partialTick);
        float bodyRoll = drone.bodyRoll(partialTick);
        float rpm = drone.rotorRpm(partialTick);
        if (rpm <= 0.001F && drone.isFlying()) {
            rpm = 0.75F;
        }
        float nowTicks = drone.tickCount + partialTick;
        float[] phase = rotorPhase.computeIfAbsent(drone, k -> new float[]{nowTicks, 0.0F});
        float dtTicks = Math.max(0.0F, Math.min(2.0F, nowTicks - phase[0]));
        phase[0] = nowTicks;
        phase[1] = (phase[1] + dtTicks * rpm * 52.0F) % 360.0F;
        float spin = phase[1];

        pose.pushPose();
        pose.mulPose(Axis.YP.rotationDegrees(-heading));
        pose.mulPose(Axis.XP.rotationDegrees(bodyPitch));
        pose.mulPose(Axis.ZP.rotationDegrees(bodyRoll));

        ObjPartMesh mesh = ObjPartMesh.get("drone", entityRenderDispatcher.distanceToSqr(drone));
        RenderType atlas = RenderType.entityCutoutNoCull(DRONE_ATLAS);
        // airframe: everything that is not a rotor or the gimbal's camera
        mesh.draw(pose, buffers, atlas, packedLight, g -> !g.startsWith("prop_")
                && !g.equals("gimbal_camera_body") && !g.equals("gimbal_lens")
                && !g.equals("gimbal_lens_ring"));

        // rotors, each about its own motor axis
        final float[][] hubs = {
                {-0.1579F, -0.2012F}, {0.2155F, -0.2012F},
                {0.2155F, 0.1722F}, {-0.1579F, 0.1722F}};
        for (int i = 0; i < 4; i++) {
            final String prefix = "prop_" + (i + 1) + "_";
            pose.pushPose();
            pose.translate(hubs[i][0], 0.0, hubs[i][1]);
            pose.mulPose(Axis.YP.rotationDegrees(spin + i * 20.0F));
            pose.translate(-hubs[i][0], 0.0, -hubs[i][1]);
            mesh.draw(pose, buffers, atlas, packedLight, g -> g.startsWith(prefix));
            pose.popPose();
        }

        // gimbal camera stays 3-axis stabilized against body pitch/roll, then tilts to gimbal pitch
        pose.pushPose();
        pose.translate(-0.0108, 0.0539, 0.0515);
        pose.mulPose(Axis.ZP.rotationDegrees(-bodyRoll));
        pose.mulPose(Axis.XP.rotationDegrees(-bodyPitch));
        pose.mulPose(Axis.XP.rotationDegrees(-pitch));
        pose.translate(0.0108, -0.0539, -0.0515);
        mesh.draw(pose, buffers, atlas, packedLight, g -> g.equals("gimbal_camera_body")
                || g.equals("gimbal_lens") || g.equals("gimbal_lens_ring"));
        if (drone.isLive()) {
            box(pose, buffers.getBuffer(RenderType.entityCutoutNoCull(TEXTURE)), LightTexture.FULL_BRIGHT, 0.017F, 0.081F, 0.03F, 0.041F, 0.085F, 0.05F, TALLY);
        }
        pose.popPose();

        if (drone.path().isPlaying()) {
            box(pose, buffers.getBuffer(RenderType.entityCutoutNoCull(TEXTURE)), LightTexture.FULL_BRIGHT, 0.015F, 0.249F, 0.03F, 0.043F, 0.254F, 0.05F, ORANGE);
        }
        pose.popPose();
    }

    @Override
    public ResourceLocation getTextureLocation(DroneEntity drone) {
        return TEXTURE;
    }

    private static void box(PoseStack pose, VertexConsumer vc, int light,
                            float x0, float y0, float z0, float x1, float y1, float z1, int tile) {
        float u0 = ((tile % 8) * 8 + 0.5F) / 64.0F;
        float u1 = ((tile % 8) * 8 + 7.5F) / 64.0F;
        float v0 = ((tile / 8) * 8 + 0.5F) / 64.0F;
        float v1 = ((tile / 8) * 8 + 7.5F) / 64.0F;
        PoseStack.Pose p = pose.last();
        quad(p, vc, light, u0, v0, u1, v1, x0, y0, z1, x1, y0, z1, x1, y0, z0, x0, y0, z0, 0, -1, 0);
        quad(p, vc, light, u0, v0, u1, v1, x0, y1, z0, x1, y1, z0, x1, y1, z1, x0, y1, z1, 0, 1, 0);
        quad(p, vc, light, u0, v0, u1, v1, x1, y0, z0, x1, y1, z0, x0, y1, z0, x0, y0, z0, 0, 0, -1);
        quad(p, vc, light, u0, v0, u1, v1, x0, y0, z1, x0, y1, z1, x1, y1, z1, x1, y0, z1, 0, 0, 1);
        quad(p, vc, light, u0, v0, u1, v1, x0, y0, z0, x0, y1, z0, x0, y1, z1, x0, y0, z1, -1, 0, 0);
        quad(p, vc, light, u0, v0, u1, v1, x1, y0, z1, x1, y1, z1, x1, y1, z0, x1, y0, z0, 1, 0, 0);
    }

    private static void quad(PoseStack.Pose p, VertexConsumer vc, int light,
                             float u0, float v0, float u1, float v1,
                             float ax, float ay, float az, float bx, float by, float bz,
                             float cx, float cy, float cz, float dx, float dy, float dz,
                             float nx, float ny, float nz) {
        vertex(p, vc, light, ax, ay, az, u0, v1, nx, ny, nz);
        vertex(p, vc, light, bx, by, bz, u1, v1, nx, ny, nz);
        vertex(p, vc, light, cx, cy, cz, u1, v0, nx, ny, nz);
        vertex(p, vc, light, dx, dy, dz, u0, v0, nx, ny, nz);
    }

    private static void vertex(PoseStack.Pose p, VertexConsumer vc, int light,
                               float x, float y, float z, float u, float v,
                               float nx, float ny, float nz) {
        vc.vertex(p.pose(), x, y, z)
                .color(255, 255, 255, 255)
                .uv(u, v)
                .overlayCoords(OverlayTexture.NO_OVERLAY)
                .uv2(light)
                .normal(p.normal(), nx, ny, nz)
                .endVertex();
    }
}
