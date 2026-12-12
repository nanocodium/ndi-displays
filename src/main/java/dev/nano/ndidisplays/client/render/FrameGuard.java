package dev.nano.ndidisplays.client.render;

import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import dev.nano.ndidisplays.NdiDisplays;
import dev.nano.ndidisplays.client.CameraFeedManager;
import dev.nano.ndidisplays.compat.theatrical.TheatricalCompat;
import dev.nano.ndidisplays.compat.theatrical.TheatricalLazyQueue;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ViewportEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.lwjgl.opengl.GL11C;
import org.lwjgl.opengl.GL30C;

/**
 * Keeps what off-screen cameras draw off the player's screen — this mod's and everyone else's.
 *
 * <p>Several stage mods render the world more than once a frame: the rigs here, Concert Stage's
 * own cameras. Two things turn that into a picture stuck over the game window, typically the
 * player's own body as a camera sees it. A mod can leave its framebuffer bound at the top of the
 * frame; vanilla clears whatever is bound, so the screen keeps the previous image and the world
 * is drawn over it. And fixtures drawn for a foreign camera queue beams and bloom on shared lists
 * that are only drained in the player's frame, with the camera's matrices baked in.
 *
 * <p>Both are settled here, once per frame, just before the player's world is cleared and drawn.
 */
@Mod.EventBusSubscriber(modid = NdiDisplays.MODID, value = Dist.CLIENT)
public final class FrameGuard {

    private static boolean frameOpen;

    private FrameGuard() {
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void onFrameStart(TickEvent.RenderTickEvent event) {
        frameOpen = event.phase == TickEvent.Phase.START;
    }

    /** The last hook before LevelRenderer clears the bound framebuffer. */
    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void onCameraSetup(ViewportEvent.ComputeCameraAngles event) {
        Minecraft mc = Minecraft.getInstance();
        if (CameraFeedManager.isCapturing() || event.getCamera() != mc.gameRenderer.getMainCamera()) {
            return;
        }
        // glClear honours these as well: a leftover scissor box or mask clears only part.
        RenderSystem.disableScissor();
        RenderSystem.colorMask(true, true, true, true);
        RenderSystem.depthMask(true);
        mc.getMainRenderTarget().bindWrite(true);
        // Once per frame: a portal mod nests whole world renders inside the player's, and the
        // queues then hold the player's own beams.
        if (!frameOpen) {
            return;
        }
        frameOpen = false;
        if (TheatricalCompat.LOADED) {
            TheatricalLazyQueue.isolate();
        }
        if (LedWallRenderer.SHIMMER_LOADED) {
            ShimmerCompat.discardQueuedBloom();
        }
    }

    /**
     * Whether the world is being drawn for anything but the player's own eyes: one of our captures,
     * or another mod's camera, which hands the dispatchers a Camera of its own.
     */
    public static boolean isOffscreenPass() {
        if (CameraFeedManager.isCapturing()) {
            return true;
        }
        Minecraft mc = Minecraft.getInstance();
        Camera drawing = mc.getBlockEntityRenderDispatcher().camera;
        return drawing != null && drawing != mc.gameRenderer.getMainCamera();
    }

    /**
     * Runs something that binds framebuffers as a side effect (creating one does) and puts back
     * whichever was bound. During another mod's camera pass that is not the main target.
     */
    public static <T> T keepingTarget(java.util.function.Supplier<T> job) {
        int framebuffer = GL11C.glGetInteger(GL30C.GL_DRAW_FRAMEBUFFER_BINDING);
        int[] viewport = new int[4];
        GL11C.glGetIntegerv(GL11C.GL_VIEWPORT, viewport);
        try {
            return job.get();
        } finally {
            GlStateManager._glBindFramebuffer(GL30C.GL_FRAMEBUFFER, framebuffer);
            GlStateManager._viewport(viewport[0], viewport[1], viewport[2], viewport[3]);
        }
    }
}
