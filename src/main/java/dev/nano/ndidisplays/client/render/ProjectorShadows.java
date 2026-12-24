package dev.nano.ndidisplays.client.render;

import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.pipeline.TextureTarget;
import dev.nano.ndidisplays.NdiDisplays;
import dev.nano.ndidisplays.block.NdiCameraBlockEntity;
import dev.nano.ndidisplays.block.ProjectionScreenBlockEntity;
import dev.nano.ndidisplays.block.ProjectorBlockEntity;
import dev.nano.ndidisplays.client.CameraFeedManager;
import com.mojang.blaze3d.platform.GlStateManager;
import net.minecraft.client.Minecraft;
import org.lwjgl.opengl.GL11C;
import org.lwjgl.opengl.GL12C;
import org.lwjgl.opengl.GL14C;
import org.lwjgl.opengl.GL15C;
import org.lwjgl.opengl.GL21C;
import org.lwjgl.opengl.GL30C;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.joml.Matrix4f;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;

/**
 * Per-projector shadow maps: the world's depth rendered from the projector's own lens.
 *
 * This is what turns the projector into a physical light. The drape shader compares every
 * fragment's projector-space depth against this map — anything nearer the lens shadows
 * everything behind it, at pixel resolution, entities and players included. Silhouettes scale
 * with distance exactly as in life, because that is just what a perspective depth compare does.
 *
 * The pass reuses the NDI capture engine (the machinery that already renders the world from
 * arbitrary cameras with all its restore/isolation hygiene) pointed at a private depth target.
 * Each pass draws the world a second time, so a map is only redone as often as it shows: every
 * frame while the projector itself moves, {@link Effort#moving} apart while something in its light
 * does, {@link Effort#still} otherwise, and all of them together stay within a share of the frame
 * time. The shadow camera renders a symmetric padded frustum that covers
 * whatever lens shift and keystone push outside the base cone; the lookup matrix stored here is
 * the one the pass really used, so the compare never drifts from the render.
 */
@Mod.EventBusSubscriber(modid = NdiDisplays.MODID, value = Dist.CLIENT)
public final class ProjectorShadows {

    /**
     * Side of the map, how long to wait between passes while something moves and while nothing does,
     * and how many times as long as they took passes rest. 2048² gives near-4K silhouette sharpness
     * for the memory of a single 1080p frame per projector; the PCF radius scales with the texel,
     * so edges tighten automatically.
     */
    private record Effort(int size, long moving, long still, long rest) {
    }

    private static Effort effort() {
        return switch (dev.nano.ndidisplays.ClientConfig.shadowDetail()) {
            case LOW -> new Effort(1024, 100L, 500L, 8L);
            case MEDIUM -> new Effort(1024, 50L, 250L, 5L);
            case HIGH -> new Effort(2048, 33L, 125L, 3L);
            case ULTRA -> new Effort(3072, 16L, 100L, 2L);
        };
    }

    /** Depth compare bias in METRES; adjustable via -Dndidisplays.projectorShadowBias. */
    public static final float BIAS = Float.parseFloat(
            System.getProperty("ndidisplays.projectorShadowBias", "0.06"));

    /** Projectors not rendered for this long lose their map (and its GPU memory). */
    private static final long EXPIRE_MS = 10_000L;

    /** True while the depth pass renders, so drapes and frustum lines stay out of their own map. */
    public static boolean inDepthPass;

    private static long restUntil;

    public static final class Shadow {
        /** Depth only, copied out of the {@link #canvas} all projectors take turns drawing on. */
        private int depth;
        private int size;
        /** Lookup matrix of the most recent pass (projection * view actually used), relative to {@link #origin}. */
        public Matrix4f matrix = new Matrix4f();
        /** Far plane of the most recent pass, for linearizing depth in the shader. */
        public float farPlane = 256.0F;
        public boolean ready;
        /** Where the most recent pass looked from. Kept out of the matrix: floats run out far from spawn. */
        public Vec3 origin = Vec3.ZERO;
        long lastSeen;
        long lastPass;
        ProjectorLight light;
        private final CameraFeedManager.CameraView seen = new CameraFeedManager.CameraView();
        /** What the last pass was taken of: the projector's own pose, and everything in its light. */
        private int aim;
        private int scene;

        /** The depth texture of the most recent pass. */
        public int depth() {
            return depth;
        }

        /** Its side in pixels. */
        public int size() {
            return size;
        }

        private void keep(RenderTarget from) {
            if (depth == 0) {
                depth = GlStateManager._genTexture();
            }
            GlStateManager._bindTexture(depth);
            if (size != from.width) {
                size = from.width;
                GL15C.glBindBuffer(GL21C.GL_PIXEL_UNPACK_BUFFER, 0);
                GL11C.glTexImage2D(GL11C.GL_TEXTURE_2D, 0, GL14C.GL_DEPTH_COMPONENT24, size, size, 0,
                        GL11C.GL_DEPTH_COMPONENT, GL11C.GL_FLOAT, (java.nio.ByteBuffer) null);
                GL11C.glTexParameteri(GL11C.GL_TEXTURE_2D, GL11C.GL_TEXTURE_MIN_FILTER, GL11C.GL_NEAREST);
                GL11C.glTexParameteri(GL11C.GL_TEXTURE_2D, GL11C.GL_TEXTURE_MAG_FILTER, GL11C.GL_NEAREST);
                GL11C.glTexParameteri(GL11C.GL_TEXTURE_2D, GL11C.GL_TEXTURE_WRAP_S, GL12C.GL_CLAMP_TO_EDGE);
                GL11C.glTexParameteri(GL11C.GL_TEXTURE_2D, GL11C.GL_TEXTURE_WRAP_T, GL12C.GL_CLAMP_TO_EDGE);
                GL11C.glTexParameteri(GL11C.GL_TEXTURE_2D, GL14C.GL_TEXTURE_COMPARE_MODE, GL11C.GL_NONE);
            }
            int read = GL11C.glGetInteger(GL30C.GL_READ_FRAMEBUFFER_BINDING);
            GL30C.glBindFramebuffer(GL30C.GL_READ_FRAMEBUFFER, from.frameBufferId);
            GL11C.glCopyTexSubImage2D(GL11C.GL_TEXTURE_2D, 0, 0, 0, 0, 0, size, size);
            GL30C.glBindFramebuffer(GL30C.GL_READ_FRAMEBUFFER, read);
        }

        private void free() {
            if (depth != 0) {
                GlStateManager._deleteTexture(depth);
                depth = 0;
                size = 0;
                ready = false;
            }
        }
    }

    private static RenderTarget canvas;

    private static void dropCanvas() {
        if (canvas != null) {
            canvas.destroyBuffers();
            canvas = null;
        }
    }

    private static final List<Shadow> SHADOWS = new ArrayList<>();

    private ProjectorShadows() {
    }

    /** Renderer check-in: this projector is on screen and wants shadows. */
    static Shadow register(ProjectorLight light) {
        Shadow s = light.shadow;
        if (s == null) {
            s = new Shadow();
            light.shadow = s;
            SHADOWS.add(s);
        }
        s.lastSeen = System.currentTimeMillis();
        s.light = light;
        return s;
    }

    @SubscribeEvent
    public static void onRenderTick(TickEvent.RenderTickEvent event) {
        if (event.phase != TickEvent.Phase.START) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.level == null || CameraFeedManager.isCapturing()
                || ShaderPackCompat.shaderPackActive()) {
            return;
        }
        long now = System.currentTimeMillis();

        // Expire maps for projectors no renderer has claimed recently.
        Iterator<Shadow> it = SHADOWS.iterator();
        while (it.hasNext()) {
            Shadow s = it.next();
            if (now - s.lastSeen > EXPIRE_MS) {
                s.light.shadow = null;
                s.free();
                it.remove();
            }
        }

        if (SHADOWS.isEmpty()) {
            dropCanvas();
            SceneDepth.free();
            return;
        }

        long nanos = System.nanoTime();
        if (nanos - restUntil < 0L && nanos - restUntil > -1_000_000_000L) {
            return;
        }
        Effort effort = effort();
        // At most one depth pass per frame: the most overdue.
        Shadow due = null;
        long most = 0L;
        for (Shadow s : SHADOWS) {
            if (now - s.lastSeen > 250L) {
                continue; // not currently rendered
            }
            long since = s.ready ? now - s.lastPass : Long.MAX_VALUE / 2;
            long wait = aimOf(s) != s.aim ? 0L
                    : since >= effort.still() ? effort.still()
                    : since < effort.moving() ? Long.MAX_VALUE
                    : sceneOf(mc, s) != s.scene ? effort.moving() : Long.MAX_VALUE;
            if (wait != Long.MAX_VALUE && since - wait >= most) {
                most = since - wait;
                due = s;
            }
        }
        if (due == null) {
            return;
        }
        due.lastPass = now;
        due.aim = aimOf(due);
        due.scene = sceneOf(mc, due);
        renderDepth(mc, due);
        long end = System.nanoTime();
        restUntil = end + (end - nanos) * effort.rest();
    }

    private static int aimOf(Shadow s) {
        ProjectorBlockEntity be = s.light.be;
        return java.util.Objects.hash(s.light.lens, ProjectorRenderer.lensDirection(be), be.getFov(), be.getAspect(),
                be.getFar(), be.getKeystoneH(), be.getKeystoneV(), be.getShiftH(), be.getShiftV());
    }

    /** Changes when anything that can cast a shadow in this light has moved. */
    private static int sceneOf(Minecraft mc, Shadow s) {
        double far = s.light.be.getFar();
        Vec3 from = s.light.lens;
        Vec3 to = from.add(ProjectorRenderer.lensDirection(s.light.be).scale(far));
        int hash = 1;
        for (var entity : mc.level.getEntities((net.minecraft.world.entity.Entity) null,
                new net.minecraft.world.phys.AABB(from, to).inflate(Math.min(far, 24.0)))) {
            hash += entity.getId() * 31 + entity.position().hashCode() * 17
                    + Float.floatToIntBits(entity.getYRot()) * 13 + Float.floatToIntBits(entity.getXRot()) * 7
                    + Float.floatToIntBits(entity.getYHeadRot()) * 5
                    + (entity instanceof net.minecraft.world.entity.LivingEntity living && living.swinging
                            ? living.swingTime + 1 : 0);
        }
        for (var screen : ProjectionScreenBlockEntity.inClientLevel(mc.level)) {
            if (screen.getBlockPos().distToCenterSqr(from) < (far + 32.0) * (far + 32.0)) {
                hash += screen.getBlockPos().hashCode() * 31 + Float.floatToIntBits(screen.shownOut()) * 17
                        + Float.floatToIntBits(screen.pictureWidth());
            }
        }
        return hash;
    }

    private static void renderDepth(Minecraft mc, Shadow shadow) {
        ProjectorBlockEntity be = shadow.light.be;
        // The shadow camera starts just past the projector's own block, or its mount would
        // shadow the picture.
        Vec3 dir = ProjectorRenderer.lensDirection(be);
        Vec3 origin = shadow.light.lens.add(dir.scale(ProjectorLight.clearOfBody(be) + 0.15));

        // Symmetric square frustum wide enough to contain the (possibly shifted, keystoned,
        // wide) image frustum. Whatever the pad wastes in texels it buys in correctness.
        double fovV = be.getFov();
        double fovH = Math.toDegrees(2.0 * Math.atan(
                Math.tan(Math.toRadians(fovV * 0.5)) * be.getAspect()));
        double pad = 1.0 + 0.7 * Math.max(Math.abs(be.getKeystoneH()), Math.abs(be.getKeystoneV()))
                + 0.6 * Math.max(Math.abs(be.getShiftH()), Math.abs(be.getShiftV()));
        float fov = (float) Math.min(150.0, Math.max(30.0, Math.max(fovV, fovH) * pad * 1.1));

        // Angles in Minecraft's camera convention (pitch positive = down), derived from the
        // actual lens direction so the pass and the lookup can never disagree about aim.
        float yaw = (float) Math.toDegrees(Math.atan2(-dir.x, dir.z));
        float pitch = (float) -Math.toDegrees(Math.asin(Math.max(-1.0, Math.min(1.0, dir.y))));

        // Rain and snow are camera-space streak planes; in a depth map they read as thousands
        // of tiny occluders peppering every surface with shadow noise. The beam ignores weather.
        float oldRain = mc.level.getRainLevel(1.0F);
        float oldThunder = mc.level.getThunderLevel(1.0F);
        mc.level.setRainLevel(0.0F);
        mc.level.setThunderLevel(0.0F);
        // So would clouds, and they are drawn from scratch each time.
        var clouds = mc.options.cloudStatus();
        var oldClouds = clouds.get();
        clouds.value = net.minecraft.client.CloudStatus.OFF;
        // Nothing past the picture's far edge is compared against the map.
        double wide = Math.tan(Math.toRadians(fov * 0.5));
        double reach = be.getFar() * Math.sqrt(1.0 + 2.0 * wide * wide);
        int size = effort().size();
        if (canvas == null || canvas.width != size) {
            dropCanvas();
            canvas = FrameGuard.keepingTarget(() -> new TextureTarget(size, size, true, Minecraft.ON_OSX));
        }
        inDepthPass = true;
        try {
            CameraFeedManager.captureDepth(
                    new NdiCameraBlockEntity.ViewState(origin, yaw, pitch), fov, canvas, shadow.seen, reach);
        } finally {
            inDepthPass = false;
            clouds.value = oldClouds;
            mc.level.setRainLevel(oldRain);
            mc.level.setThunderLevel(oldThunder);
        }

        shadow.keep(canvas);

        // The lookup matrix mirrors the pass EXACTLY. The view is built the way vanilla builds
        // its camera matrix — rotX(pitch) · rotY(yaw+180) · the eye is subtracted at lookup — not a lookAt
        // reconstruction, so the compare cannot drift from the render by a convention.
        Matrix4f view = new Matrix4f()
                .rotationX((float) Math.toRadians(pitch))
                .rotateY((float) Math.toRadians(yaw + 180.0F));
        shadow.origin = origin;
        Matrix4f proj = new Matrix4f().perspective(
                (float) Math.toRadians(fov), 1.0F, 0.05F, mc.gameRenderer.getDepthFar());
        shadow.matrix = proj.mul(view);
        shadow.farPlane = mc.gameRenderer.getDepthFar();
        shadow.ready = true;
    }

    /** Dimension change / disconnect: all GPU targets go. */
    public static void clearAll() {
        for (Shadow s : SHADOWS) {
            s.free();
            s.light.shadow = null;
        }
        SHADOWS.clear();
        dropCanvas();
        SceneDepth.free();
        ProjectorLight.clearAll();
    }
}
