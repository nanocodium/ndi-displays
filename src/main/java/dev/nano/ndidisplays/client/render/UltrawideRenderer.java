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
import org.joml.Matrix4f;

/** Bends the live feed over the ultrawide monitor's glass; the numbers are those of tools/models/desk.py. */
final class UltrawideRenderer {

    private static final float RADIUS = 44.8F / 16.0F;
    private static final float MIDDLE_Z = 11.6F / 16.0F;
    /** Half the angle the picture covers. */
    private static final float HALF = 0.545F;
    private static final float Y0 = 1.84F / 16.0F;
    private static final float Y1 = Y0 + 2.0F * HALF * RADIUS * 9.0F / 32.0F;
    private static final float ASPECT = 32.0F / 9.0F;
    private static final float LIFT = 0.03F / 16.0F;
    private static final int STRIPS = 48;

    private UltrawideRenderer() {
    }

    static void render(ProMonitorBlockEntity be, PoseStack pose) {
        String source = be.getSourceName();
        if (source.isBlank()) {
            return;
        }
        int tex = ScreenVideo.textureId(source);
        if (tex == 0) {
            return;
        }
        // How much of the glass the picture covers, and how much of the picture is used.
        float wide = ScreenVideo.aspect(source, ASPECT) / ASPECT;
        float shown = 1.0F;
        float tall = 1.0F;
        float du = 1.0F;
        float dv = 1.0F;
        switch (be.getFit()) {
            case WHOLE -> {
                shown = Math.min(1.0F, wide);
                tall = Math.min(1.0F, 1.0F / wide);
            }
            case FILL -> {
                du = Math.min(1.0F, 1.0F / wide);
                dv = Math.min(1.0F, wide);
            }
            default -> {
            }
        }
        float middle = (Y0 + Y1) / 2.0F;
        float y0 = middle - (Y1 - Y0) / 2.0F * tall;
        float y1 = middle + (Y1 - Y0) / 2.0F * tall;

        pose.pushPose();
        pose.translate(0.5, 0.0, 0.5);
        pose.mulPose(Axis.YP.rotationDegrees(-(be.getFacing().toYRot() + 180.0F)));
        pose.translate(-0.5, 0.0, -0.5);
        RenderSystem.setShader(net.minecraft.client.renderer.GameRenderer::getPositionTexShader);
        RenderSystem.setShaderTexture(0, tex);
        float light = be.getBrightness();
        RenderSystem.setShaderColor(light, light, light, 1.0F);
        RenderSystem.enableDepthTest();
        RenderSystem.depthMask(true);
        RenderSystem.disableBlend();
        RenderSystem.disableCull();
        RenderSystem.enablePolygonOffset();
        RenderSystem.polygonOffset(-1.0F, -10.0F);
        Matrix4f mat = pose.last().pose();
        BufferBuilder b = Tesselator.getInstance().getBuilder();
        b.begin(VertexFormat.Mode.TRIANGLE_STRIP, DefaultVertexFormat.POSITION_TEX);
        for (int i = 0; i <= STRIPS; i++) {
            float u = i / (float) STRIPS;
            float angle = HALF * shown * (1.0F - 2.0F * u); // the viewer's left is +x
            float r = RADIUS - LIFT;
            float x = 0.5F + r * (float) Math.sin(angle);
            float z = MIDDLE_Z - RADIUS + r * (float) Math.cos(angle);
            b.vertex(mat, x, y1, z).uv(0.5F + (u - 0.5F) * du, 0.5F - dv / 2.0F).endVertex();
            b.vertex(mat, x, y0, z).uv(0.5F + (u - 0.5F) * du, 0.5F + dv / 2.0F).endVertex();
        }
        BufferUploader.drawWithShader(b.end());
        RenderSystem.polygonOffset(0.0F, 0.0F);
        RenderSystem.disablePolygonOffset();
        RenderSystem.setShaderColor(1.0F, 1.0F, 1.0F, 1.0F);
        RenderSystem.enableCull();
        pose.popPose();
    }
}
