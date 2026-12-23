package dev.nano.ndidisplays.client.render;

import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.pipeline.TextureTarget;
import dev.nano.ndidisplays.NdiDisplays;
import dev.nano.ndidisplays.block.NdiCameraBlockEntity;
import dev.nano.ndidisplays.block.ProjectionScreenBlockEntity;
import dev.nano.ndidisplays.block.ProjectorBlockEntity;
import dev.nano.ndidisplays.client.CameraFeedManager;
import net.minecraft.client.Minecraft;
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
 * frame while the projector itself moves, {@link #MOVING_MS} apart while something in its light
 * does, {@link #STILL_MS} otherwise, and all of them together stay within a share of the frame
 * time. The shadow camera renders a symmetric padded frustum that covers
 * whatever lens shift and keystone push outside the base cone; the lookup matrix stored here is
 * the one the pass really used, so the compare never drifts from the render.
 */
@Mod.EventBusSubscriber(modid = NdiDisplays.MODID, value = Dist.CLIENT)
public final class ProjectorShadows {

    // 2048² gives near-4K silhouette sharpness for the memory of a single 1080p frame per
    // projector; the PCF radius scales with the texel, so edges tighten automatically.
    public static final int MAP_SIZE = 2048;

    /** Depth compare bias in METRES; adjustable via -Dndidisplays.projectorShadowBias. */
    public static final float BIAS = Float.parseFloat(
            System.getProperty("ndidisplays.projectorShadowBias", "0.06"));

    /** Projectors not rendered for this long lose their map (and its GPU memory). */
    private static final long EXPIRE_MS = 10_000L;

    /** True while the depth pass renders, so drapes and frustum lines stay out of their own map. */
    public static boolean inDepthPass;

    private static final long MOVING_MS = 33L;
    private static final long STILL_MS = 125L;
    /** Passes rest this many times as long as they took. */
    private static final long REST = 3L;
    private static long restUntil;

    public static final class Shadow {
        public final RenderTarget target = new TextureTarget(MAP_SIZE, MAP_SIZE, true, Minecraft.ON_OSX);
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
    }

    private static final List<Shadow> SHADOWS = new ArrayList<>();

    private ProjectorShadows() {
    }

    /** Renderer check-in: this projector is on screen and wants shadows. */
    static Shadow register(ProjectorLight light) {
        Shadow s = light.shadow;
        if (s == null) {
            s = FrameGuard.keepingTarget(Shadow::new);
            light.shadow = s;
            SHADOWS.add(s);
            // keepingTarget, because this runs inside the block entity pass and creating a target
            // clears it: that binds it, sets the viewport to 2048², then unbinds to the window.
            // Everything drawn after this in the frame went to the wrong place. The target to
            // return to is not always main: another mod's camera may be what is drawing us.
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
                s.target.destroyBuffers();
                it.remove();
            }
        }

        long nanos = System.nanoTime();
        if (nanos - restUntil < 0L && nanos - restUntil > -1_000_000_000L) {
            return;
        }
        // At most one depth pass per frame: the most overdue.
        Shadow due = null;
        long most = 0L;
        for (Shadow s : SHADOWS) {
            if (now - s.lastSeen > 250L) {
                continue; // not currently rendered
            }
            long since = s.ready ? now - s.lastPass : Long.MAX_VALUE / 2;
            long wait = aimOf(s) != s.aim ? 0L
                    : since >= STILL_MS ? STILL_MS
                    : since < MOVING_MS ? Long.MAX_VALUE
                    : sceneOf(mc, s) != s.scene ? MOVING_MS : Long.MAX_VALUE;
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
        restUntil = end + (end - nanos) * REST;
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
        // The shadow camera starts just past the head's own geometry. From the block's centre
        // the projector's own model is in shot — most of it backface-culls away from inside,
        // but the handle bar's underside faced the lens and stamped a clean dark square into
        // the middle of every beam: the projector shadowing itself.
        Vec3 dir = ProjectorRenderer.lensDirection(be);
        Vec3 origin = shadow.light.lens.add(dir.scale(0.85));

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
        inDepthPass = true;
        try {
            CameraFeedManager.captureDepth(
                    new NdiCameraBlockEntity.ViewState(origin, yaw, pitch), fov, shadow.target, shadow.seen, reach);
        } finally {
            inDepthPass = false;
            clouds.value = oldClouds;
            mc.level.setRainLevel(oldRain);
            mc.level.setThunderLevel(oldThunder);
        }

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
            s.target.destroyBuffers();
            s.light.shadow = null;
        }
        SHADOWS.clear();
        ProjectorLight.clearAll();
    }
}
