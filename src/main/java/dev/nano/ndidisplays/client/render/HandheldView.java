package dev.nano.ndidisplays.client.render;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexFormat;
import dev.nano.ndidisplays.NdiDisplays;
import dev.nano.ndidisplays.client.CameraFeedManager;
import dev.nano.ndidisplays.client.ShoulderOperatorMode;
import dev.nano.ndidisplays.client.ndi.NdiHost;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraftforge.client.event.RenderHandEvent;
import org.joml.Matrix4f;

/**
 * The camcorder in its holder's own view: level, pointing where they look, its fold-out monitor
 * turned to them with the picture it is sending. Looking through it (V) puts it out of sight.
 */
public final class HandheldView {

    // The monitor's glass in the item mesh, as its holder sees it; from handheld.py.
    private static final float LEFT_X = 0.0991F;
    private static final float LEFT_Z = 0.3451F;
    private static final float RIGHT_X = 0.3495F;
    private static final float RIGHT_Z = 0.3983F;
    private static final float TOP = 0.5256F;
    private static final float BOTTOM = 0.3720F;

    private HandheldView() {
    }

    /** Called by {@link ShoulderRigFeed}'s subscriber. */
    static void onRenderHand(RenderHandEvent event) {
        if (CameraFeedManager.isCapturing()) {
            return;
        }
        if (ShoulderOperatorMode.throughHandheld()) {
            event.setCanceled(true);
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || !event.getItemStack().is(NdiDisplays.HANDHELD_CAMERA_ITEM.get())) {
            return;
        }
        event.setCanceled(true);
        boolean right = (event.getHand() == InteractionHand.MAIN_HAND) == (mc.player.getMainArm() == HumanoidArm.RIGHT);
        PoseStack pose = event.getPoseStack();
        pose.pushPose();
        pose.translate(right ? 0.34F : -0.20F, -0.30F - 0.6F * event.getEquipProgress(), -0.72F);
        mc.getEntityRenderDispatcher().getItemInHandRenderer().renderItem(mc.player, event.getItemStack(),
                right ? ItemDisplayContext.FIRST_PERSON_RIGHT_HAND : ItemDisplayContext.FIRST_PERSON_LEFT_HAND,
                !right, pose, event.getMultiBufferSource(), event.getPackedLight());
        pose.translate(-0.5F, -0.5F, -0.5F); // what the item renderer does to get from the middle to the corner
        picture(pose.last().pose());
        pose.popPose();
    }

    private static void picture(Matrix4f at) {
        int texture = CameraFeedManager.shoulderCaptureTexture();
        int w = CameraFeedManager.shoulderCaptureWidth();
        int h = CameraFeedManager.shoulderCaptureHeight();
        if (texture == 0 || w <= 0 || h <= 0 || !NdiHost.shouldBroadcastHandheld()) {
            return;
        }
        // fills the glass, cutting the sides or the top and bottom off as needed
        float glass = (RIGHT_X - LEFT_X) / (TOP - BOTTOM);
        float du = Math.min(1.0F, glass / (w / (float) h)) / 2.0F;
        float dv = Math.min(1.0F, w / (float) h / glass) / 2.0F;
        RenderSystem.setShader(GameRenderer::getPositionTexShader);
        RenderSystem.setShaderTexture(0, texture);
        RenderSystem.setShaderColor(1.0F, 1.0F, 1.0F, 1.0F);
        RenderSystem.enableDepthTest();
        RenderSystem.disableBlend();
        RenderSystem.disableCull();
        RenderSystem.polygonOffset(-1.0F, -10.0F);
        RenderSystem.enablePolygonOffset();
        BufferBuilder b = Tesselator.getInstance().getBuilder();
        b.begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_TEX);
        b.vertex(at, LEFT_X, BOTTOM, LEFT_Z).uv(0.5F - du, 0.5F - dv).endVertex(); // the capture is bottom-up
        b.vertex(at, RIGHT_X, BOTTOM, RIGHT_Z).uv(0.5F + du, 0.5F - dv).endVertex();
        b.vertex(at, RIGHT_X, TOP, RIGHT_Z).uv(0.5F + du, 0.5F + dv).endVertex();
        b.vertex(at, LEFT_X, TOP, LEFT_Z).uv(0.5F - du, 0.5F + dv).endVertex();
        BufferUploader.drawWithShader(b.end());
        RenderSystem.polygonOffset(0.0F, 0.0F);
        RenderSystem.disablePolygonOffset();
        RenderSystem.enableCull();
    }
}
