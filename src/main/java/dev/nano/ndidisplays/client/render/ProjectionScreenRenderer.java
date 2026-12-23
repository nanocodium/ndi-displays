package dev.nano.ndidisplays.client.render;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import dev.nano.ndidisplays.block.ProjectionScreenBlockEntity;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;

/**
 * The case, the cloth that is out of it, and the weighted bar at its end.
 *
 * <p>The case and the bar are metres of extrusion, put end to end and stretched a little to come out
 * at the right length. The cloth is drawn here: white with a black mask round it, held flat by a
 * cable down each side, and black on the back. It is drawn into the projectors' shadow maps like
 * everything else, so a lowered screen keeps the light off the wall behind it.
 */
public class ProjectionScreenRenderer implements BlockEntityRenderer<ProjectionScreenBlockEntity> {

    private static final ResourceLocation ATLAS = GearTexture.of("projection_screen");

    /** Underside of the case above the block's floor; the mesh stands on 0. */
    private static final float CASE_Y = 0.71F;
    /** The case is this much longer than the cloth is wide; its end caps come on top. */
    private static final float CASE_EXTRA = 0.10F;
    private static final float BAR_EXTRA = 0.07F;
    /** How far the cables pull the sides of the cloth in, halfway down. */
    private static final float BOW = 0.022F;
    private static final float BORDER = ProjectionScreenBlockEntity.BORDER;
    private static final double DETAIL_SQ = 28.0 * 28.0;

    @Override
    public void render(ProjectionScreenBlockEntity be, float partialTick, PoseStack pose,
                       MultiBufferSource buffers, int light, int overlay) {
        ProjectionScreenBlockEntity.frame(partialTick);
        float out = be.shownOut();
        float cloth = be.pictureWidth() + 2.0F * BORDER;
        ObjPartMesh mesh = ObjPartMesh.get("projection_screen");
        RenderType solid = RenderType.entityCutoutNoCull(ATLAS);
        // A screen on a moving rig is drawn away from its block position: one light for all of it there.
        boolean placed = be.getLevel() != null && be.getLevel().getBlockEntity(be.getBlockPos()) == be;

        pose.pushPose();
        pose.translate(0.5, 0.0, 0.5);
        pose.mulPose(Axis.YP.rotationDegrees(-be.facing().toYRot()));

        float length = cloth + CASE_EXTRA;
        float z = be.caseZ();
        extrusion(mesh, be, pose, buffers, solid, "body", length, CASE_Y, z, placed, light);
        part(mesh, pose, buffers, solid, "end_l", -length / 2.0F, CASE_Y, z, lightAt(be, placed, light, -length / 2.0F, 0.8F, z));
        part(mesh, pose, buffers, solid, "end_r", length / 2.0F, CASE_Y, z, lightAt(be, placed, light, length / 2.0F, 0.8F, z));
        String bracket = be.onWall() ? "bracket_wall" : "bracket_top";
        int brackets = Math.max(2, Math.round(length / 2.5F) + 1);
        for (int i = 0; i < brackets; i++) {
            float x = Mth.lerp(i / (brackets - 1.0F), -length / 2.0F + 0.25F, length / 2.0F - 0.25F);
            part(mesh, pose, buffers, solid, bracket, x, CASE_Y, z, lightAt(be, placed, light, x, 0.8F, z));
        }

        float bottom = ProjectionScreenBlockEntity.SLOT_Y - out;
        float barLength = cloth + BAR_EXTRA;
        extrusion(mesh, be, pose, buffers, solid, "bar", barLength, bottom, be.clothZ(), placed, light);
        for (int side = -1; side <= 1; side += 2) {
            float x = side * barLength / 2.0F;
            part(mesh, pose, buffers, solid, side < 0 ? "bar_l" : "bar_r", x, bottom, be.clothZ(),
                    lightAt(be, placed, light, x, bottom, be.clothZ()));
        }

        if (out > 0.002F) {
            cloth(be, pose, buffers.getBuffer(RenderType.entityCutout(FallbackTextures.whiteLocation())),
                    out, placed, light);
        }
        pose.popPose();
    }

    private static void extrusion(ObjPartMesh mesh, ProjectionScreenBlockEntity be, PoseStack pose, MultiBufferSource buffers,
                                  RenderType type, String part, float length, float y, float z, boolean placed, int light) {
        int count = Math.max(1, Math.round(length));
        float each = length / count;
        for (int i = 0; i < count; i++) {
            float x = -length / 2.0F + (i + 0.5F) * each;
            pose.pushPose();
            pose.translate(x, y, z);
            pose.scale(each, 1.0F, 1.0F);
            mesh.draw(pose, buffers, type, lightAt(be, placed, light, x, y, z), part::equals);
            pose.popPose();
        }
    }

    private static void part(ObjPartMesh mesh, PoseStack pose, MultiBufferSource buffers, RenderType type,
                             String part, float x, float y, float z, int light) {
        pose.pushPose();
        pose.translate(x, y, z);
        mesh.draw(pose, buffers, type, light, part::equals);
        pose.popPose();
    }

    private static int lightAt(ProjectionScreenBlockEntity be, boolean placed, int light, float x, float y, float z) {
        return placed ? LevelRenderer.getLightColor(be.getLevel(), BlockPos.containing(be.world(x, y, z))) : light;
    }

    // ------------------------------------------------------------------ the cloth

    private static void cloth(ProjectionScreenBlockEntity be, PoseStack pose, VertexConsumer vc,
                              float out, boolean placed, int light) {
        float top = ProjectionScreenBlockEntity.SLOT_Y + 0.015F;
        float bottom = ProjectionScreenBlockEntity.SLOT_Y - out;
        float whiteLow = Math.min(bottom + BORDER, top);
        float whiteHigh = Math.min(whiteLow + be.pictureHeight(), top);
        float half = be.pictureWidth() / 2.0F;
        float z = be.clothZ();
        Cloth c = new Cloth(be, pose.last(), vc, placed, light, z, bottom, be.travel());

        // front: mask, white, mask, black drop
        c.rows(-half, half, false, bottom, whiteLow, 1, 10);
        c.rows(-half, half, false, whiteLow, whiteHigh, 1, 236);
        c.rows(-half, half, false, whiteHigh, top, 1, 10);
        for (int side = -1; side <= 1; side += 2) {
            c.rows(side * half, side * (half + BORDER), true, bottom, top, side, 10);
        }
        // back
        c.back(half + BORDER, bottom, top);
        if (ObjPartMesh.distanceSq(be.getBlockPos()) < DETAIL_SQ) {
            c.cables(half + BORDER, bottom, top);
        }
    }

    /** Lays rectangles of cloth, lit from the blocks they hang in. */
    private record Cloth(ProjectionScreenBlockEntity be, PoseStack.Pose pose, VertexConsumer vc, boolean placed,
                         int light, float z, float bottom, float travel) {

        /** @param side 1, or -1 when b is to the left of a; the b edge follows the cable when bowed */
        void rows(float a, float b, boolean bowed, float low, float high, int side, int shade) {
            if (high - low < 1.0E-4F) {
                return;
            }
            int rows = Mth.ceil((high - low) / (bowed ? 0.35F : 1.0F));
            int columns = Math.max(1, Mth.ceil(Math.abs(b - a)));
            for (int r = 0; r < rows; r++) {
                float y0 = Mth.lerp(r / (float) rows, low, high);
                float y1 = Mth.lerp((r + 1) / (float) rows, low, high);
                for (int i = 0; i < columns; i++) {
                    float x0 = Mth.lerp(i / (float) columns, a, b);
                    float x1 = Mth.lerp((i + 1) / (float) columns, a, b);
                    float in0 = bowed ? side * bow(y0) : 0.0F;
                    float in1 = bowed ? side * bow(y1) : 0.0F;
                    if (side > 0) {
                        quad(x0, x1 - in0, x1 - in1, x0, y0, y1, z, shade, 1);
                    } else {
                        quad(x1 - in0, x0, x0, x1 - in1, y0, y1, z, shade, 1);
                    }
                }
            }
        }

        void back(float half, float low, float high) {
            int rows = Math.max(1, Mth.ceil((high - low) / 0.35F));
            for (int r = 0; r < rows; r++) {
                float y0 = Mth.lerp(r / (float) rows, low, high);
                float y1 = Mth.lerp((r + 1) / (float) rows, low, high);
                float x0 = half - bow(y0);
                float x1 = half - bow(y1);
                quad(x0, -x0, -x1, x1, y0, y1, z - 0.002F, 14, -1);
            }
        }

        /** Steel cable down each side, through tabs welded to the edge of the cloth. */
        void cables(float half, float low, float high) {
            int rows = Math.max(1, Mth.ceil((high - low) / 0.25F));
            for (int side = -1; side <= 1; side += 2) {
                for (int r = 0; r < rows; r++) {
                    // counted from the bar, so that the tabs travel with the cloth
                    float y0 = low + r * 0.25F;
                    float y1 = Math.min(y0 + 0.25F, high);
                    float x0 = side * (half - bow(y0) + 0.014F);
                    float x1 = side * (half - bow(y1) + 0.014F);
                    both(x0 - 0.002F, x0 + 0.002F, x1 + 0.002F, x1 - 0.002F, y0, y1, 120);
                    if (y0 + 0.14F < high) {
                        float e0 = side * (half - bow(y0 + 0.1F) + 0.002F);
                        float e1 = e0 + side * 0.016F;
                        both(Math.min(e0, e1), Math.max(e0, e1), Math.max(e0, e1), Math.min(e0, e1),
                                y0 + 0.11F, y0 + 0.14F, 34);
                    }
                }
            }
        }

        /** The cable hangs in a shallow curve between the roller and the bar. */
        private float bow(float y) {
            float t = Mth.clamp((y - bottom) / Math.max(0.1F, travel), 0.0F, 1.0F);
            return BOW * 4.0F * t * (1.0F - t);
        }

        private void both(float a0, float b0, float b1, float a1, float y0, float y1, int shade) {
            quad(a0, b0, b1, a1, y0, y1, z, shade, 1);
            quad(b0, a0, a1, b1, y0, y1, z, shade, -1);
        }

        private void quad(float x0, float x1, float x2, float x3, float y0, float y1, float at, int shade, int way) {
            vertex(x0, y0, at, shade, way);
            vertex(x1, y0, at, shade, way);
            vertex(x2, y1, at, shade, way);
            vertex(x3, y1, at, shade, way);
        }

        private void vertex(float x, float y, float at, int shade, int way) {
            vc.vertex(pose.pose(), x, y, at)
                    .color(shade, shade, shade, 255)
                    .uv(0.5F, 0.5F)
                    .overlayCoords(OverlayTexture.NO_OVERLAY)
                    .uv2(lightAt(be, placed, light, x, y, at))
                    .normal(pose.normal(), 0.0F, 0.0F, way)
                    .endVertex();
        }
    }

    @Override
    public boolean shouldRenderOffScreen(ProjectionScreenBlockEntity be) {
        return true;
    }

    @Override
    public int getViewDistance() {
        return 160;
    }
}
