package dev.nano.ndidisplays.client.render;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import dev.nano.ndidisplays.block.NdiCameraBlockEntity;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;

/**
 * Draws the camera rigs from their meshes (tools/models/cameras.py), part by part: each part is
 * turned, raised or stretched the way the machine moves it, with the same angles the NDI capture
 * takes its picture from.
 */
public class CameraRenderer implements BlockEntityRenderer<NdiCameraBlockEntity> {

    private static final ResourceLocation BROADCAST = GearTexture.of("broadcast_camera");
    private static final ResourceLocation PTZ = GearTexture.of("ptz_camera");
    private static final ResourceLocation JIB = GearTexture.of("jib_camera");
    private static final ResourceLocation TRACK = GearTexture.of("track_camera");

    @Override
    public void render(NdiCameraBlockEntity be, float partialTick, PoseStack pose,
                       MultiBufferSource buffers, int packedLight, int packedOverlay) {
        if (be.sockets() != null) {
            be.sockets().draw(pose, buffers);
        }
        switch (be.getKind()) {
            case BROADCAST -> renderBroadcast(be, pose, buffers, packedLight);
            case PTZ -> renderPtz(be, pose, buffers, packedLight);
            case JIB -> renderJib(be, partialTick, pose, buffers, packedLight);
            case TRACK -> renderTrack(be, partialTick, pose, buffers, packedLight);
        }
    }

    /**
     * The generated ENG-camera mesh. Three articulation layers, exactly the fluid-head reality:
     * the tripod stands still with the block's facing, the head and pan bars swing with pan, and
     * the camera body with everything bolted to it tips with tilt around the head drum's axis.
     */
    private void renderBroadcast(NdiCameraBlockEntity be, PoseStack pose,
                                 MultiBufferSource buffers, int light) {
        ObjPartMesh mesh = ObjPartMesh.get("broadcast_camera", ObjPartMesh.distanceSq(be.getBlockPos()));
        RenderType type = RenderType.entityCutoutNoCull(BROADCAST);
        boolean live = be.isActive();

        pose.pushPose();
        pose.translate(0.5, 0.0, 0.5);
        pose.mulPose(Axis.YP.rotationDegrees(-be.getFacing().toYRot()));
        mesh.draw(pose, buffers, type, light,
                g -> g.startsWith("tripod") || g.startsWith("spreader"));

        // The tripod column stands at z=-0.0215, not the block centre: pan about ITS axis,
        // or the head sweeps a circle around the tripod instead of turning on it.
        pose.translate(0.0, 0.0, -0.0215);
        pose.mulPose(Axis.YP.rotationDegrees(-be.getPan()));
        pose.translate(0.0, 0.0, 0.0215);
        mesh.draw(pose, buffers, type, light, g -> g.startsWith("head_") || g.startsWith("pan_"));

        // tilt about the head drum axis
        pose.translate(0.0, 0.975, -0.0365);
        pose.mulPose(Axis.XP.rotationDegrees(-be.getTilt()));
        pose.translate(0.0, -0.975, 0.0365);
        mesh.draw(pose, buffers, type, light, g -> !g.startsWith("tripod") && !g.startsWith("spreader")
                && !g.startsWith("head_") && !g.startsWith("pan_")
                && !g.equals("tally_lamp") && !g.equals("battery_led") && !g.equals("side_led"));
        mesh.draw(pose, buffers, type, live ? LightTexture.FULL_BRIGHT : light,
                g -> g.equals("tally_lamp"));
        mesh.draw(pose, buffers, type, LightTexture.FULL_BRIGHT,
                g -> g.equals("battery_led") || g.equals("side_led"));
        dev.nano.ndidisplays.client.face.ControlFaces.finder(be, pose, buffers);
        pose.popPose();
    }

    /**
     * The generated PTZ mesh: the base and its rear I/O hold the block's facing, the turntable
     * and yoke pan, and the head barrel tilts around the yoke's axle.
     */
    private void renderPtz(NdiCameraBlockEntity be, PoseStack pose,
                           MultiBufferSource buffers, int light) {
        ObjPartMesh mesh = ObjPartMesh.get("ptz_camera", ObjPartMesh.distanceSq(be.getBlockPos()));
        RenderType type = RenderType.entityCutoutNoCull(PTZ);
        float[] pt = be.getEasedPanTilt();
        boolean live = be.isActive();

        pose.pushPose();
        pose.translate(0.5, 0.0, 0.5);
        pose.mulPose(Axis.YP.rotationDegrees(-be.getFacing().toYRot()));
        mesh.draw(pose, buffers, type, light, "base_body"::equals);
        mesh.draw(pose, buffers, type, live ? LightTexture.FULL_BRIGHT : light,
                g -> g.equals("base_led"));

        pose.mulPose(Axis.YP.rotationDegrees(-pt[0]));
        mesh.draw(pose, buffers, type, light,
                g -> g.equals("base_turntable") || g.equals("yoke"));

        // tilt about the yoke axle
        pose.translate(0.0, 0.42, -0.014);
        pose.mulPose(Axis.XP.rotationDegrees(-pt[1]));
        pose.translate(0.0, -0.42, 0.014);
        mesh.draw(pose, buffers, type, light, g -> g.equals("head") || g.equals("lens"));
        pose.popPose();
    }

    /** Length of one bay of the boom in the mesh, blocks. */
    private static final float BAY = 0.7F;
    /** How far the boom reaches behind the pivot, to the counterweights. */
    private static final float TAIL = 0.9F;

    /**
     * The jib: base with the block, fulcrum and seat turning with the arm, the boom tipping on it,
     * and the remote head hung level from the tip.
     */
    private void renderJib(NdiCameraBlockEntity be, float partialTick, PoseStack pose,
                           MultiBufferSource buffers, int light) {
        ObjPartMesh mesh = ObjPartMesh.get("jib_camera", ObjPartMesh.distanceSq(be.getBlockPos()));
        RenderType type = RenderType.entityCutoutNoCull(JIB);
        float[] arm = be.getJibArmAngles(partialTick);
        float len = be.getJibArmLength();

        pose.pushPose();
        pose.translate(0.5, 0.0, 0.5);
        pose.pushPose();
        pose.mulPose(Axis.YP.rotationDegrees(-be.getFacing().toYRot()));
        mesh.draw(pose, buffers, type, light, "base"::equals);
        dev.nano.ndidisplays.client.face.ControlFaces.jib(be, arm, pose, buffers);
        pose.popPose();

        pose.translate(0.0, 1.05, 0.0);
        pose.pushPose();
        pose.mulPose(Axis.YP.rotationDegrees(-arm[0]));
        mesh.draw(pose, buffers, type, light, "fulcrum"::equals);

        pose.pushPose();
        pose.mulPose(Axis.XP.rotationDegrees(-arm[1]));
        mesh.draw(pose, buffers, type, light, "weights"::equals);
        // whole bays, eased a little longer or shorter to end exactly at the tip
        int bays = Math.max(1, Math.round((len + TAIL) / BAY));
        float fit = (len + TAIL) / (bays * BAY);
        for (int i = 0; i < bays; i++) {
            pose.pushPose();
            pose.translate(0.0, 0.0, -TAIL + i * BAY * fit);
            pose.scale(1.0F, 1.0F, fit);
            mesh.draw(pose, buffers, type, light, "boom"::equals);
            pose.popPose();
        }
        pose.popPose();

        // Outside the boom's tilt: an operator's chair on a crane stays level however it is flown.
        pose.translate(0.0, -0.35, -1.6);
        mesh.draw(pose, buffers, type, light, "seat"::equals);
        pose.popPose();

        Vec3 tip = Vec3.directionFromRotation(-arm[1], arm[0]).scale(len);
        pose.translate(tip.x, tip.y, tip.z);
        pose.mulPose(Axis.YP.rotationDegrees(-(arm[0] + be.getPan())));
        mesh.draw(pose, buffers, type, light, "head_yoke"::equals);
        pose.translate(0.0, -0.175, 0.0);
        renderHead(mesh, pose, buffers, type, be.getTilt(), light, be.isActive());
        pose.popPose();
    }

    /** The remote camera, tipped about its axis, with its tally lit while on air. */
    private static void renderHead(ObjPartMesh mesh, PoseStack pose, MultiBufferSource buffers,
                                   RenderType type, float tilt,
                                   int light, boolean live) {
        pose.mulPose(Axis.XP.rotationDegrees(-tilt));
        mesh.draw(pose, buffers, type, light, "head_camera"::equals);
        mesh.draw(pose, buffers, type, live ? LightTexture.FULL_BRIGHT : light, "head_tally"::equals);
    }

    /** Height of the slewing ring the pedestal stands on, above the rail. */
    private static final float RING = 0.095F;
    /** Top of the pedestal above the ring, where the telescopic column comes out. */
    private static final float PEDESTAL = 0.42F;

    /**
     * The motion control robot. The dolly follows the rails so its wheels stay square to them
     * through a bend; everything above the ring slews with pan, which is what gives the rig its
     * reach. The head lands on {@link NdiCameraBlockEntity#MILO_HEAD_UP} and
     * {@link NdiCameraBlockEntity#MILO_HEAD_FORWARD}, where the capture takes its picture.
     */
    private void renderTrack(NdiCameraBlockEntity be, float partialTick, PoseStack pose,
                             MultiBufferSource buffers, int light) {
        ObjPartMesh mesh = ObjPartMesh.get("track_camera", ObjPartMesh.distanceSq(be.getBlockPos()));
        RenderType type = RenderType.entityCutoutNoCull(TRACK);
        pose.pushPose();
        pose.translate(0.5, 0.0, 0.5);
        mesh.draw(pose, buffers, type, light, "station"::equals);
        pose.popPose();

        Vec3 dolly = be.getDollyPos(partialTick).subtract(Vec3.atLowerCornerOf(be.getBlockPos()));
        pose.pushPose();
        pose.translate(dolly.x, dolly.y, dolly.z);
        pose.mulPose(Axis.YP.rotationDegrees(-be.getDollyYaw(partialTick)));
        mesh.draw(pose, buffers, type, light, "dolly"::equals);

        pose.translate(0.0, RING, 0.0);
        pose.mulPose(Axis.YP.rotationDegrees(-be.getPan()));
        mesh.draw(pose, buffers, type, light, "pedestal"::equals);
        dev.nano.ndidisplays.client.face.ControlFaces.dolly(be, dolly.subtract(0.5, 0, 0.5), pose, buffers);

        float raised = be.getTrackColumn();
        if (raised > 0.01F) {
            float stage = raised / 3.0F;
            for (int i = 0; i < 3; i++) {
                String tube = "column_" + (i + 1);
                pose.pushPose();
                pose.translate(0.0, PEDESTAL + i * stage, 0.0);
                pose.scale(1.0F, stage, 1.0F);
                mesh.draw(pose, buffers, type, light, tube::equals);
                pose.popPose();
                if (i < 2) {
                    String collar = "collar_" + (i + 1);
                    pose.pushPose();
                    pose.translate(0.0, PEDESTAL + (i + 1) * stage, 0.0);
                    mesh.draw(pose, buffers, type, light, collar::equals);
                    pose.popPose();
                }
            }
        }
        pose.translate(0.0, raised, 0.0);
        mesh.draw(pose, buffers, type, light, "arm"::equals);
        pose.translate(0.0, NdiCameraBlockEntity.MILO_HEAD_UP - RING, NdiCameraBlockEntity.MILO_HEAD_FORWARD);
        renderHead(mesh, pose, buffers, type, be.getTilt(), light, be.isActive());
        pose.popPose();
    }

    @Override
    public boolean shouldRenderOffScreen(NdiCameraBlockEntity be) {
        return true;
    }

    @Override
    public int getViewDistance() {
        return 128;
    }
}
