package dev.nano.ndidisplays.client.render;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.mojang.math.Axis;
import dev.nano.ndidisplays.block.ProMonitorBlockEntity;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import org.joml.Matrix4f;

/**
 * Puts the live feed on the production monitor's panel. The chassis is the block model; this
 * pass draws exactly one quad, on the mesh's own screen bounds, through the same rotation.
 */
public class ProMonitorRenderer implements BlockEntityRenderer<ProMonitorBlockEntity> {

    // The "screen" part of meshes/pro_monitor.obj, front face. The panel leans back five degrees,
    // so its top edge is further back than its bottom edge and the picture has to lean with it.
    private static final float SCR_X0 = 0.004692F;
    private static final float SCR_X1 = 0.995308F;
    private static final float SCR_Y0 = 0.192103F;
    private static final float SCR_Y1 = 0.758614F;
    private static final float SCR_Z0 = 0.600262F;
    private static final float SCR_Z1 = 0.550850F;
    // The same for meshes/wedge_monitor.obj, which lies back fifty degrees.
    private static final float WDG_X0 = 0.031250F;
    private static final float WDG_X1 = 0.968750F;
    private static final float WDG_Y0 = 0.093750F;
    private static final float WDG_Y1 = 0.432721F;
    private static final float WDG_Z0 = 0.850000F;
    private static final float WDG_Z1 = 0.446030F;
    /** Clearance off the glass; polygon offset, not distance, is what keeps it in front. */
    private static final float LIFT = 0.0008F;

    @Override
    public void render(ProMonitorBlockEntity be, float partialTick, PoseStack pose,
                       MultiBufferSource buffers, int packedLight, int packedOverlay) {
        if (be.sockets() != null) {
            be.sockets().draw(pose, buffers);
        }
        if (be.getBlockState().getBlock() instanceof dev.nano.ndidisplays.block.UltrawideMonitorBlock) {
            UltrawideRenderer.render(be, pose);
            return;
        }
        String source = be.getSourceName();
        if (source.isBlank()) {
            return; // the mesh's own dark glass reads as a monitor that is off
        }
        int tex = ScreenVideo.textureId(source);
        if (tex == 0) {
            return;
        }
        pose.pushPose();
        pose.translate(0.5, 0.0, 0.5);
        pose.mulPose(Axis.YP.rotationDegrees(-(be.getFacing().toYRot() + 180.0F)));
        pose.translate(-0.5, 0.0, -0.5);
        boolean inverted = be.isInverted();
        if (inverted) {
            // Hung by its foot: the chassis is turned 180 degrees about the screen normal, the
            // same turn as the blockstate (x 180 then y + 180) ...
            pose.translate(0.5, 0.5, 0.0);
            pose.mulPose(Axis.ZP.rotationDegrees(180.0F));
            pose.translate(-0.5, -0.5, 0.0);
        }
        // ... and the picture is turned back, as a processor would flip it, so it reads upright.
        float u0 = inverted ? 1.0F : 0.0F;
        float u1 = 1.0F - u0;
        float vTop = inverted ? 1.0F : 0.0F;
        float vBottom = 1.0F - vTop;

        RenderSystem.setShader(net.minecraft.client.renderer.GameRenderer::getPositionTexShader);
        RenderSystem.setShaderTexture(0, tex);
        float b = be.getBrightness();
        RenderSystem.setShaderColor(b, b, b, 1.0F);
        RenderSystem.enableDepthTest();
        RenderSystem.depthMask(true);
        RenderSystem.disableBlend();
        RenderSystem.disableCull();
        RenderSystem.enablePolygonOffset();
        RenderSystem.polygonOffset(-1.0F, -10.0F);
        boolean wedge = be.isWedge();
        float x0 = wedge ? WDG_X0 : SCR_X0;
        float x1 = wedge ? WDG_X1 : SCR_X1;
        float y0 = wedge ? WDG_Y0 : SCR_Y0;
        float y1 = wedge ? WDG_Y1 : SCR_Y1;
        float z0 = (wedge ? WDG_Z0 : SCR_Z0) + LIFT;
        float z1 = (wedge ? WDG_Z1 : SCR_Z1) + LIFT;
        Matrix4f mat = pose.last().pose();
        BufferBuilder builder = Tesselator.getInstance().getBuilder();
        builder.begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_TEX);
        builder.vertex(mat, x0, y0, z0).uv(u0, vBottom).endVertex();
        builder.vertex(mat, x1, y0, z0).uv(u1, vBottom).endVertex();
        builder.vertex(mat, x1, y1, z1).uv(u1, vTop).endVertex();
        builder.vertex(mat, x0, y1, z1).uv(u0, vTop).endVertex();
        BufferUploader.drawWithShader(builder.end());
        RenderSystem.polygonOffset(0.0F, 0.0F);
        RenderSystem.disablePolygonOffset();
        RenderSystem.setShaderColor(1.0F, 1.0F, 1.0F, 1.0F);
        RenderSystem.enableCull();
        pose.popPose();
    }

    @Override
    public int getViewDistance() {
        return 128;
    }
}
