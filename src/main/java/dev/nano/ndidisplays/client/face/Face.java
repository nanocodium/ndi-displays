package dev.nano.ndidisplays.client.face;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.blaze3d.vertex.VertexFormat;
import dev.nano.ndidisplays.client.render.FallbackTextures;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Vector3f;

import javax.annotation.Nullable;

/**
 * A flat part of a model that something is drawn on or pressed: a status screen, a row of keys.
 *
 * Its own coordinates run from {@code corner}, right and down as the operator sees them, in the
 * model's units (sixteenths of a block for block models facing north, hundredths for the camera
 * rigs' meshes). {@code unit} is one of those in blocks.
 */
public record Face(Vector3f corner, Vector3f right, Vector3f down, float unit) {

    private static final float BLOCK = 1.0F / 16.0F;

    /** An upright front looking north, at depth {@code z}: across = 16 - x, down = 16 - y. */
    public static Face front(float z) {
        return new Face(new Vector3f(16, 16, z), new Vector3f(-1, 0, 0), new Vector3f(0, -1, 0), BLOCK);
    }

    /** A worktop at height {@code y}, for an operator to the north: across = 16 - x, down = 16 - z. */
    public static Face top(float y) {
        return new Face(new Vector3f(16, y, 16), new Vector3f(-1, 0, 0), new Vector3f(0, 0, -1), BLOCK);
    }

    /** Any flat part, from its upper and lower left corners as the operator in the north sees them. */
    public static Face between(Vector3f upper, Vector3f lower, float unit) {
        return new Face(upper, new Vector3f(-1, 0, 0), new Vector3f(lower).sub(upper).normalize(), unit);
    }

    private Vector3f out() {
        return new Vector3f(down).cross(right);
    }

    // ------------------------------------------------------------------ pressing

    /** Where the player's crosshair meets this part of the block, or null if it looks past it. */
    @Nullable
    public float[] aimed(BlockPos pos, Direction facing) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null) {
            return null;
        }
        float turn = (float) Math.toRadians(facing.toYRot() + 180.0F);
        Vec3 from = mc.player.getEyePosition().subtract(Vec3.atBottomCenterOf(pos));
        Vec3 look = mc.player.getViewVector(1.0F);
        Vector3f eye = new Vector3f((float) from.x, (float) from.y, (float) from.z).rotateY(turn).add(0.5F, 0, 0.5F);
        Vector3f way = new Vector3f((float) look.x, (float) look.y, (float) look.z).rotateY(turn);
        return met(eye, way);
    }

    /** Where a line of sight in the model's own frame, in blocks, meets this part, or null if it looks past it. */
    @Nullable
    public float[] met(Vector3f eye, Vector3f look) {
        Vector3f way = new Vector3f(look);
        Vector3f out = out();
        float towards = way.dot(out);
        if (towards > -1.0e-4F) {
            return null;
        }
        Vector3f start = new Vector3f(corner).mul(unit);
        Vector3f hit = way.mul(new Vector3f(start).sub(eye).dot(out) / towards).add(eye).sub(start);
        return new float[]{hit.dot(right) / unit, hit.dot(down) / unit};
    }

    // ------------------------------------------------------------------ drawing

    /** Puts a block entity renderer's pose into the model's own frame, as the blockstate turns it. */
    public static void turn(PoseStack pose, Direction facing) {
        pose.translate(0.5, 0.0, 0.5);
        pose.mulPose(com.mojang.math.Axis.YP.rotationDegrees(-(facing.toYRot() + 180.0F)));
        pose.translate(-0.5, 0.0, -0.5);
    }

    /** Something to draw with on this face; the pose must be in the model's frame and stay there. */
    public Pen pen(PoseStack pose, MultiBufferSource buffers) {
        Vector3f out = out();
        Matrix4f at = new Matrix4f(pose.last().pose()).translate(corner.x * unit, corner.y * unit, corner.z * unit)
                .mul(new Matrix4f(right.x, right.y, right.z, 0, down.x, down.y, down.z, 0, out.x, out.y, out.z, 0, 0, 0, 0, 1))
                .scale(unit);
        return new Pen(at, buffers, 0.002F / unit);
    }

    /** Draws self-lit shapes, text and pictures; each later {@link #raise} goes on top of what is there. */
    public static final class Pen {

        private final Matrix4f at;
        private final MultiBufferSource buffers;
        private final float step;
        private float height;

        private Pen(Matrix4f at, MultiBufferSource buffers, float step) {
            this.at = at;
            this.buffers = buffers;
            this.step = step;
            this.height = step;
        }

        public Pen raise() {
            height += step;
            return this;
        }

        public void box(float x, float y, float w, float h, int argb) {
            VertexConsumer vc = buffers.getBuffer(RenderType.entityTranslucentEmissive(FallbackTextures.whiteLocation()));
            corner(vc, x, y, argb);
            corner(vc, x, y + h, argb);
            corner(vc, x + w, y + h, argb);
            corner(vc, x + w, y, argb);
        }

        private void corner(VertexConsumer vc, float x, float y, int argb) {
            vc.vertex(at, x, y, height).color(argb >> 16 & 255, argb >> 8 & 255, argb & 255, argb >>> 24)
                    .uv(0.5F, 0.5F).overlayCoords(OverlayTexture.NO_OVERLAY).uv2(LightTexture.FULL_BRIGHT)
                    .normal(0, 1, 0).endVertex();
        }

        /** One line, {@code size} tall, squeezed no further than cutting its end off at {@code width}. */
        public void text(String text, float x, float y, float size, float width, int argb) {
            line(text, x, y, size, width, argb, false);
        }

        public void centred(String text, float x, float y, float size, float width, int argb) {
            line(text, x, y, size, width, argb, true);
        }

        private void line(String text, float x, float y, float size, float width, int argb, boolean centred) {
            Font font = Minecraft.getInstance().font;
            float scale = size / 7.0F; // capitals are seven font pixels tall
            String fits = font.plainSubstrByWidth(text, (int) (width / scale));
            float left = centred ? -font.width(fits) / 2.0F + 0.5F : 0.0F;
            font.drawInBatch(fits, left, 0.0F, argb, false, new Matrix4f(at).translate(x, y, height).scale(scale),
                    buffers, Font.DisplayMode.NORMAL, 0, LightTexture.FULL_BRIGHT);
        }

        /** A live picture, whole, as large as fits the box. */
        public void video(int texture, float aspect, float x, float y, float w, float h) {
            float pw = Math.min(w, h * aspect);
            float ph = pw / aspect;
            float px = x + (w - pw) / 2.0F;
            float py = y + (h - ph) / 2.0F;
            RenderSystem.setShader(net.minecraft.client.renderer.GameRenderer::getPositionTexShader);
            RenderSystem.setShaderTexture(0, texture);
            RenderSystem.setShaderColor(1.0F, 1.0F, 1.0F, 1.0F);
            RenderSystem.enableDepthTest();
            RenderSystem.depthMask(true);
            RenderSystem.disableBlend();
            RenderSystem.disableCull();
            BufferBuilder b = Tesselator.getInstance().getBuilder();
            b.begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_TEX);
            b.vertex(at, px, py, height).uv(0, 0).endVertex();
            b.vertex(at, px, py + ph, height).uv(0, 1).endVertex();
            b.vertex(at, px + pw, py + ph, height).uv(1, 1).endVertex();
            b.vertex(at, px + pw, py, height).uv(1, 0).endVertex();
            BufferUploader.drawWithShader(b.end());
            RenderSystem.enableCull();
        }
    }
}
