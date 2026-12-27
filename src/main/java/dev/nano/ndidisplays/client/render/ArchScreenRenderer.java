package dev.nano.ndidisplays.client.render;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.blaze3d.vertex.VertexFormat;
import dev.nano.ndidisplays.block.ArchScreenBlockEntity;
import dev.nano.ndidisplays.block.ArchShape;
import dev.nano.ndidisplays.block.CropWindow;
import dev.nano.ndidisplays.client.ClientSetup;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;

/**
 * Draws the arched LED screen: a slab standing in one plane, cut to an {@link ArchShape}. As a band
 * the picture bends along the arch; filled, it stays straight and the arch masks it.
 */
public class ArchScreenRenderer implements BlockEntityRenderer<ArchScreenBlockEntity> {

    /** Cabinet depth behind the LED surface, blocks. */
    private static final float THICKNESS = 0.12F;

    private static final float PIXEL_GAP = 0.15F;
    private static final float CALIBRATION_VARIANCE = 0.06F;

    @Override
    public void render(ArchScreenBlockEntity be, float partialTick, PoseStack poseStack,
                       MultiBufferSource buffers, int packedLight, int packedOverlay) {
        if (be.getLevel() == null) {
            return;
        }
        ArchShape shape = be.getShape();
        Vec3 fwd = Vec3.atLowerCornerOf(be.getFacing().getNormal());
        // to the right for somebody looking at the picture
        Vec3 right = Vec3.atLowerCornerOf(be.getFacing().getCounterClockWise().getNormal());
        Vec3 back = new Vec3(0.5, 0.5 + be.getUpOffset(), 0.5)
                .add(right.scale(be.getSideOffset())).add(fwd.scale(be.getOutOffset()));
        Vec3 face = back.add(fwd.scale(THICKNESS));

        int segments = shape.segments();
        ArchShape.Cut[] cuts = new ArchShape.Cut[segments + 1];
        for (int i = 0; i <= segments; i++) {
            cuts[i] = shape.cut(i / (double) segments);
        }

        Matrix4f mat = poseStack.last().pose();

        // --- Cabinet (buffered): back, top and bottom edges, end caps.
        VertexConsumer solid = buffers.getBuffer(
                RenderType.entityCutoutNoCull(FallbackTextures.whiteLocation()));
        for (int i = 0; i < segments; i++) {
            ArchShape.Cut a = cuts[i];
            ArchShape.Cut b = cuts[i + 1];
            CurvedScreenRenderer.litQuad(solid, mat, packedLight, 0.13F,
                    top(back, right, a), bottom(back, right, a), bottom(back, right, b), top(back, right, b));
            CurvedScreenRenderer.litQuad(solid, mat, packedLight, 0.20F,
                    top(face, right, a), top(face, right, b), top(back, right, b), top(back, right, a));
            CurvedScreenRenderer.litQuad(solid, mat, packedLight, 0.18F,
                    bottom(face, right, a), bottom(back, right, a), bottom(back, right, b), bottom(face, right, b));
        }
        for (ArchShape.Cut end : new ArchShape.Cut[]{cuts[0], cuts[segments]}) {
            CurvedScreenRenderer.litQuad(solid, mat, packedLight, 0.22F,
                    top(face, right, end), bottom(face, right, end), bottom(back, right, end), top(back, right, end));
        }

        // --- LED surface.
        int mode = be.getTestPattern();
        CropWindow crop = be.crop();
        // Before the shader-pack branch, so the screen still lights the stage under a pack.
        if (LedWallRenderer.SHIMMER_LOADED) {
            ScreenLights.updateArch(be.getBlockPos(), face, right, fwd, shape, be.getSourceName(), mode, crop,
                    be.getEffectiveBrightness());
        }
        if (ShaderPackCompat.shaderPackActive()) {
            renderShaderPackCompat(be, mode, face, right, fwd, cuts, mat, buffers);
            return;
        }
        ShaderInstance shader = ClientSetup.ledWallShader;
        if (shader == null) {
            return;
        }
        int texId = mode == 0 ? ScreenVideo.textureId(be.getSourceName()) : FallbackTextures.white();

        shader.safeGetUniform("LedParams").set((float) (be.getPixelsPerBlock() * shape.pictureWidth()),
                (float) (be.getPixelsPerBlock() * shape.pictureHeight()),
                ScreenVideo.ledGap(PIXEL_GAP), be.getEffectiveBrightness());
        shader.safeGetUniform("LedParams2").set(be.getGamma(), (float) mode,
                (float) be.getPixelsPerBlock(), ScreenVideo.ledVariance(CALIBRATION_VARIANCE));
        shader.safeGetUniform("UvRegion").set(crop.u0(), crop.v0(), crop.du(), crop.dv());

        RenderSystem.setShader(() -> shader);
        RenderSystem.setShaderTexture(0, texId);
        RenderSystem.enableDepthTest();
        RenderSystem.depthMask(true);
        RenderSystem.disableBlend();
        RenderSystem.disableCull();

        BufferBuilder builder = Tesselator.getInstance().getBuilder();
        builder.begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_TEX_COLOR);
        for (int i = 0; i < segments; i++) {
            ArchShape.Cut a = cuts[i];
            ArchShape.Cut b = cuts[i + 1];
            CurvedScreenRenderer.vertex(builder, mat, top(face, right, a), a.u(), a.topV());
            CurvedScreenRenderer.vertex(builder, mat, top(face, right, b), b.u(), b.topV());
            CurvedScreenRenderer.vertex(builder, mat, bottom(face, right, b), b.u(), b.bottomV());
            CurvedScreenRenderer.vertex(builder, mat, bottom(face, right, a), a.u(), a.bottomV());
        }
        // Keeps the picture off its cabinet at a distance, see CurvedScreenRenderer.
        RenderSystem.polygonOffset(-1.0F, -10.0F);
        RenderSystem.enablePolygonOffset();
        BufferUploader.drawWithShader(builder.end());
        RenderSystem.polygonOffset(0.0F, 0.0F);
        RenderSystem.disablePolygonOffset();

        RenderSystem.enableCull();
    }

    private static Vec3 top(Vec3 plane, Vec3 right, ArchShape.Cut cut) {
        return plane.add(right.scale(cut.topX())).add(0, cut.topY(), 0);
    }

    private static Vec3 bottom(Vec3 plane, Vec3 right, ArchShape.Cut cut) {
        return plane.add(right.scale(cut.bottomX())).add(0, cut.bottomY(), 0);
    }

    private static void renderShaderPackCompat(ArchScreenBlockEntity be, int mode, Vec3 face, Vec3 right, Vec3 fwd,
                                               ArchShape.Cut[] cuts, Matrix4f mat, MultiBufferSource buffers) {
        ResourceLocation tex = FallbackTextures.whiteLocation();
        float cr = 1.0F;
        float cg = 1.0F;
        float cb = 1.0F;
        switch (mode) {
            case 0 -> {
                ResourceLocation video = ScreenVideo.textureLocation(be.getSourceName());
                if (video != null) {
                    tex = video;
                } else {
                    cr = cg = cb = 0.02F;
                }
            }
            case 3 -> { }
            case 4 -> cg = cb = 0.0F;
            case 5 -> cr = cb = 0.0F;
            case 6 -> cr = cg = 0.0F;
            default -> cr = cg = cb = 0.6F;
        }
        float bright = be.getEffectiveBrightness();
        cr *= bright;
        cg *= bright;
        cb *= bright;

        CropWindow crop = be.crop();
        VertexConsumer vc = buffers.getBuffer(RenderType.entityTranslucentEmissive(tex));
        for (int i = 0; i + 1 < cuts.length; i++) {
            ArchShape.Cut a = cuts[i];
            ArchShape.Cut b = cuts[i + 1];
            float ua = crop.u0() + a.u() * crop.du();
            float ub = crop.u0() + b.u() * crop.du();
            CurvedScreenRenderer.emissiveVertex(vc, mat, top(face, right, a),
                    ua, crop.v0() + a.topV() * crop.dv(), fwd, cr, cg, cb);
            CurvedScreenRenderer.emissiveVertex(vc, mat, top(face, right, b),
                    ub, crop.v0() + b.topV() * crop.dv(), fwd, cr, cg, cb);
            CurvedScreenRenderer.emissiveVertex(vc, mat, bottom(face, right, b),
                    ub, crop.v0() + b.bottomV() * crop.dv(), fwd, cr, cg, cb);
            CurvedScreenRenderer.emissiveVertex(vc, mat, bottom(face, right, a),
                    ua, crop.v0() + a.bottomV() * crop.dv(), fwd, cr, cg, cb);
        }
    }

    @Override
    public boolean shouldRenderOffScreen(ArchScreenBlockEntity be) {
        return true;
    }

    @Override
    public int getViewDistance() {
        // The mount may be far from the picture, see CurvedScreenRenderer.
        return 1024;
    }
}
