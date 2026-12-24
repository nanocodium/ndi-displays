package dev.nano.ndidisplays.client.render;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.mojang.math.Axis;
import dev.nano.ndidisplays.ClientConfig;
import dev.nano.ndidisplays.NdiDisplays;
import dev.nano.ndidisplays.block.ProjectionScreenBlockEntity;
import dev.nano.ndidisplays.block.ProjectorBlockEntity;
import dev.nano.ndidisplays.client.ClientSetup;
import dev.nano.ndidisplays.compat.littletiles.LittleTilesSurfaces;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.Mth;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.joml.Vector4f;

import java.util.ArrayList;
import java.util.List;

/**
 * Draws a projector's content onto the world.
 *
 * The pipeline is the real thing: every candidate surface point goes
 * {@code world → projector view matrix → projector projection matrix → ÷w → UV}, and the shader
 * samples the video at that UV. What makes it performant in Minecraft is that the "surface" is
 * not the whole world but a cached drape mesh: the visible block faces inside the frustum,
 * found by scanning the frustum volume and raycasting each face back to the lens for occlusion —
 * a shadow map computed at face granularity on the CPU, refreshed periodically instead of per
 * frame. Faces the projector cannot see get no quad, so a pillar in front of the lens cuts a
 * pillar-shaped hole in the image on the wall behind it, like a hand in front of a real beam.
 *
 * Projector UVs are computed per vertex (the perspective divide included), which is exact at
 * vertices and affine between them; block faces subtend small angles so the interior error is
 * invisible, and faces that span too much of the frame are subdivided until it is.
 */
@Mod.EventBusSubscriber(modid = NdiDisplays.MODID, value = Dist.CLIENT)
public class ProjectorRenderer implements BlockEntityRenderer<ProjectorBlockEntity> {

    private static final net.minecraft.resources.ResourceLocation ATLAS = GearTexture.of("venue_projector");
    private static final net.minecraft.resources.ResourceLocation CLASSROOM = GearTexture.of("classroom_projector");

    /** Base drape refresh, ms. Long throws add extra idle so a 1024 m scan cannot loop. */
    private static final long REBUILD_MS = 1500L;

    /**
     * Hard budgets. These were sized for the CPU-raycast era, when every face cost a world clip;
     * occlusion is per-pixel on the GPU now, so a face costs one quad and the caps can carry a
     * whole mountainside. A frustum needing more than this drops its farthest faces first.
     */
    private static final int MAX_FACES = 30000;
    private static final int MAX_QUADS = 30000;
    /** On top of those, so that a finely carved block near the lens cannot cost the wall its picture. */
    private static final int MAX_TILE_QUADS = 150000;
    private static final int MAX_TILE_BLOCKS = 8192;

    /** A face whose projected span exceeds this fraction of the frame gets subdivided. */
    private static final float SUBDIV_UV_SPAN = 0.08F;
    private static final int SUBDIV_MAX_DEPTH = 4;

    /** Push the drape off the surface; polygon offset does the rest at range. */
    private static final double SURFACE_EPSILON = 0.0035;

    /**
     * What the light falls on, relative to {@code anchor}: near the lens, so that float precision
     * holds however far from spawn the stage is. {@code lens} is where the light was when the faces
     * were picked; a rig in motion keeps them until it has moved on a little. {@code carved} is what
     * {@code tiles} was made from.
     */
    private record Mesh(Drape blocks, Drape tiles, List<Carved> carved, BlockPos anchor, Vec3 lens) {
        boolean isEmpty() {
            return blocks.quads.isEmpty() && tiles.quads.isEmpty();
        }
    }

    /** A LittleTiles block and its surfaces, which stay the same list until it is carved again. */
    private record Carved(BlockPos pos, List<float[]> faces) {
        boolean same(Carved other) {
            return faces == other.faces && pos.equals(other.pos);
        }
    }

    /** Quads of 4 × (x, y, z, u, v, intensity), and where they are kept on the graphics card. */
    private record Drape(List<float[]> quads, KeptMesh kept) {

        Drape(List<float[]> quads) {
            this(quads, new KeptMesh());
        }

        void draw(Matrix4f modelView, ShaderInstance shader) {
            if (!quads.isEmpty()) {
                kept.draw(quads, modelView, shader);
            }
        }

        /** The old one if it is the same and already on the card, else this, and the old one goes. */
        Drape insteadOf(Drape old, boolean sameAnchor) {
            if (old == this) {
                return this;
            }
            if (sameAnchor && same(old)) {
                return old;
            }
            old.kept.close();
            return this;
        }

        private boolean same(Drape other) {
            if (quads.size() != other.quads.size()) {
                return false;
            }
            for (int i = 0; i < quads.size(); i++) {
                if (!java.util.Arrays.equals(quads.get(i), other.quads.get(i))) {
                    return false;
                }
            }
            return true;
        }
    }

    /** Refreshes that nothing asked for take turns, or eight projectors would all scan in one frame. */
    private static final long REFRESH_GAP_MS = 60L;
    private static long lastRefresh;

    /** How far a moving lens may get from where its mesh was built. */
    private static final double MOVE_REBUILD = 0.75;

    @Override
    public void render(ProjectorBlockEntity be, float partialTick, PoseStack poseStack,
                       MultiBufferSource buffers, int packedLight, int packedOverlay) {
        Level level = be.getLevel();
        if (level == null) {
            return;
        }
        drawHead(be, poseStack, buffers, packedLight);
        if (ProjectorShadows.inDepthPass) {
            return; // the beam must not paint or line its own shadow map
        }
        if (be.sockets() != null) {
            be.sockets().draw(poseStack, buffers);
        }
        ProjectorLight light = ProjectorLight.of(be);
        if (light == null) {
            if (dev.nano.ndidisplays.compat.concertstage.CscLifts.available()) {
                return; // a stand-in on a moving truss: ProjectorLight draws the real thing
            }
            light = ProjectorLight.standIn(be);
        }
        if (later == null) {
            draw(light, poseStack, buffers, be.getBlockPos());
            return;
        }
        PoseStack pose = new PoseStack();
        pose.last().pose().set(poseStack.last().pose());
        pose.last().normal().set(poseStack.last().normal());
        ProjectorLight lit = light;
        BlockPos at = be.getBlockPos();
        later.add(() -> draw(lit, pose, buffers, at));
    }

    /** The mount as it was placed, the yoke panned on it, and the body tilted in the yoke. */
    private static void drawHead(ProjectorBlockEntity be, PoseStack pose, MultiBufferSource buffers, int light) {
        if (be.isClassroom()) {
            drawClassroom(be, pose, buffers, light);
            return;
        }
        ObjPartMesh mesh = ObjPartMesh.get("venue_projector", ObjPartMesh.distanceSq(be.getBlockPos()));
        RenderType solid = RenderType.entityCutoutNoCull(ATLAS);
        boolean hung = be.isHung();
        pose.pushPose();
        pose.translate(0.5, 0.0, 0.5);
        pose.pushPose();
        pose.mulPose(Axis.YP.rotationDegrees(-be.jackFacing().toYRot()));
        mesh.draw(pose, buffers, solid, light, (hung ? "frame" : "stand")::equals);
        pose.popPose();
        pose.mulPose(Axis.YP.rotationDegrees(-be.getYaw()));
        mesh.draw(pose, buffers, solid, light, (hung ? "yoke_hung" : "yoke_stand")::equals);
        pose.translate(0.0, be.axle(), 0.0);
        pose.mulPose(Axis.XP.rotationDegrees(-be.getPitch()));
        pose.translate(0.0, -ProjectorBlockEntity.STAND_AXLE, 0.0); // where the mesh has it
        mesh.draw(pose, buffers, solid, light, "body"::equals);
        pose.popPose();
    }

    /** The pole in two sections, one sliding in the other; under it a fork that pans and a case that tilts. */
    private static void drawClassroom(ProjectorBlockEntity be, PoseStack pose, MultiBufferSource buffers, int light) {
        ObjPartMesh mesh = ObjPartMesh.get("classroom_projector", ObjPartMesh.distanceSq(be.getBlockPos()));
        RenderType solid = RenderType.entityCutoutNoCull(CLASSROOM);
        boolean hung = be.isHung();
        double axle = be.axle();
        int below = light;
        if (hung && be.getLevel() != null && be.getLevel().getBlockEntity(be.getBlockPos()) == be) {
            below = net.minecraft.client.renderer.LevelRenderer.getLightColor(be.getLevel(),
                    be.getBlockPos().offset(0, Mth.floor(axle), 0));
        }
        pose.pushPose();
        pose.translate(0.5, 0.0, 0.5);
        pose.pushPose();
        pose.mulPose(Axis.YP.rotationDegrees(-be.jackFacing().toYRot()));
        mesh.draw(pose, buffers, solid, light, (hung ? "canopy" : "base")::equals);
        if (hung) {
            double end = axle + 1.5 / 16.0;
            double middle = Mth.lerp(0.45, end, 1.0);
            pole(mesh, "pole_outer", middle, 1.0, pose, buffers, solid, light);
            pole(mesh, "pole_inner", end, middle, pose, buffers, solid, below);
            pose.translate(0.0, middle - 0.5, 0.0);
            mesh.draw(pose, buffers, solid, below, "clamp"::equals);
        }
        pose.popPose();
        // the mesh has the axle, and the middle of the case, half a block up
        pose.translate(0.0, axle, 0.0);
        pose.mulPose(Axis.YP.rotationDegrees(-be.getYaw()));
        pose.pushPose();
        pose.translate(0.0, -0.5, 0.0);
        mesh.draw(pose, buffers, solid, below, (hung ? "joint_hung" : "joint_stand")::equals);
        pose.popPose();
        pose.mulPose(Axis.XP.rotationDegrees(-be.getPitch()));
        pose.translate(0.0, -0.5, 0.0);
        mesh.draw(pose, buffers, solid, below, (hung ? "bracket_hung" : "bracket_stand")::equals);
        pose.translate(0.0, hung ? -ProjectorBlockEntity.CLASSROOM_REACH : ProjectorBlockEntity.CLASSROOM_REACH, 0.0);
        mesh.draw(pose, buffers, solid, below, "head"::equals);
        pose.popPose();
    }

    private static void pole(ObjPartMesh mesh, String part, double from, double to, PoseStack pose,
                             MultiBufferSource buffers, RenderType type, int light) {
        pose.pushPose();
        pose.translate(0.0, from, 0.0);
        pose.scale(1.0F, (float) (to - from), 1.0F);
        mesh.draw(pose, buffers, type, light, part::equals);
        pose.popPose();
    }

    /**
     * Light drawn during the block entity pass was painted over by whichever screens happened to
     * come after it: the beam in front of an LED wall was there or not depending on the order of
     * the chunks. So it waits for the end of the pass. Null outside of one.
     */
    private static java.util.List<Runnable> later;

    @SubscribeEvent
    public static void onStage(RenderLevelStageEvent event) {
        if (event.getStage() == RenderLevelStageEvent.Stage.AFTER_ENTITIES) {
            later = new java.util.ArrayList<>();
        } else if (event.getStage() == RenderLevelStageEvent.Stage.AFTER_BLOCK_ENTITIES && later != null) {
            java.util.List<Runnable> lights = later;
            later = null;
            if (!lights.isEmpty()) {
                SceneDepth.shared(true);
                try {
                    lights.forEach(Runnable::run);
                } finally {
                    SceneDepth.shared(false);
                }
                net.minecraft.client.Minecraft.getInstance().renderBuffers().bufferSource()
                        .endBatch(net.minecraft.client.renderer.RenderType.lines());
            }
        }
    }

    /** Draws a light that no block entity in the world speaks for. {@code pose} is the bare view. */
    static void draw(ProjectorLight light, PoseStack pose, Vec3 camera, MultiBufferSource buffers) {
        BlockPos anchor = BlockPos.containing(light.lens);
        pose.pushPose();
        pose.translate(anchor.getX() - camera.x, anchor.getY() - camera.y, anchor.getZ() - camera.z);
        draw(light, pose, buffers, anchor);
        pose.popPose();
    }

    /** @param poseAnchor the block whose corner the pose's origin is at */
    private static void draw(ProjectorLight light, PoseStack poseStack, MultiBufferSource buffers,
                             BlockPos poseAnchor) {
        ProjectorBlockEntity be = light.be;
        ProjectorShadows.Shadow shadow = ProjectorShadows.register(light);
        Mesh mesh = meshFor(light, be.getLevel());
        BlockPos anchor = mesh.anchor();
        poseStack.pushPose();
        poseStack.translate(anchor.getX() - poseAnchor.getX(), anchor.getY() - poseAnchor.getY(),
                anchor.getZ() - poseAnchor.getZ());
        try {
            drawAt(be, light.lens.subtract(Vec3.atLowerCornerOf(anchor)), mesh,
                    cloths(be, light.lens, anchor), shadow, poseStack, buffers);
        } finally {
            poseStack.popPose();
        }
    }

    /** @param lens the lens, relative to the mesh's anchor, as is everything below */
    private static void drawAt(ProjectorBlockEntity be, Vec3 lens, Mesh mesh, List<float[]> cloths,
                               ProjectorShadows.Shadow shadow, PoseStack poseStack, MultiBufferSource buffers) {
        if (be.showFrustum()) {
            drawFrustum(be, lens, poseStack, buffers);
        }
        if (mesh.isEmpty() && cloths.isEmpty()) {
            return;
        }
        // One program per blend mode. A core shader's JSON blend is re-applied inside
        // drawWithShader whenever it differs from the last mode applied, so the additive JSON
        // used to override the alpha blend set below for the non-additive mode — or not,
        // depending on what had rendered before. Matching JSONs make the call below redundant
        // rather than contradicted.
        ShaderInstance shader = be.isAdditive()
                ? ClientSetup.projectorShader : ClientSetup.projectorBlendShader;
        if (shader == null || ShaderPackCompat.shaderPackActive()) {
            // Shader packs replace the world pipeline; our core shader cannot join it. The
            // frustum preview above still shows where the projector points.
            return;
        }

        int mode = be.getTestPattern();
        int texId;
        if (mode == 0) {
            texId = ScreenVideo.textureId(be.getSourceName());
            if (texId == FallbackTextures.black()) {
                return; // no signal: a projector with no input throws no light
            }
        } else {
            texId = FallbackTextures.white();
        }

        if (!cloths.isEmpty()) {
            // The cloth itself may still be waiting in a buffer, and would be drawn over its picture.
            Minecraft.getInstance().renderBuffers().bufferSource().endBatch();
            SceneDepth.stale();
        }

        shader.safeGetUniform("ProjParams").set(be.getBrightness(), be.getFeather(),
                (float) mode, be.isAdditive() ? 1.0F : 0.0F);
        // The whole optical model, in the mesh's local space and from the lens's exact position:
        // the fragment shader projects every pixel itself, so UVs are exact everywhere, not just
        // at vertices, and the image glides with a moving rig although its mesh is reused.
        shader.safeGetUniform("ProjectorMat").set(projectorMatrix(be, lens));
        // Cloth is baked through the BER pose (camera-relative view space); the shader inverts that
        // to recover block-local positions before projecting them. What is kept on the card is not.
        shader.safeGetUniform("InvPoseMat").set(new Matrix4f(poseStack.last().pose()).invert());
        java.util.function.Consumer<ShaderInstance> shadowUniforms = program -> shadow(program, mesh, shadow);
        shadowUniforms.accept(shader);
        drawBeam(be, lens, mesh.anchor(), texId, shadowUniforms, poseStack);
        shader.safeGetUniform("LensPos").set((float) lens.x, (float) lens.y, (float) lens.z, 0.0F);

        RenderSystem.setShader(() -> shader);
        RenderSystem.setShaderTexture(0, texId);
        RenderSystem.enableDepthTest();
        RenderSystem.depthMask(false);
        RenderSystem.enableBlend();
        if (be.isAdditive()) {
            RenderSystem.blendFunc(com.mojang.blaze3d.platform.GlStateManager.SourceFactor.ONE,
                    com.mojang.blaze3d.platform.GlStateManager.DestFactor.ONE);
        } else {
            RenderSystem.defaultBlendFunc();
        }
        // Winding is not normalised across the six face orientations; the geometry is already
        // one-sided by construction (only faces looking at the lens are collected).
        RenderSystem.disableCull();
        // The drape sits a hair off every surface; polygon offset keeps that hair from
        // z-fighting at distance, same treatment as the video faces on cabinets.
        RenderSystem.polygonOffset(-1.0F, -10.0F);
        RenderSystem.enablePolygonOffset();

        Matrix4f mat = poseStack.last().pose();
        if (!mesh.isEmpty()) {
            // Laid out once in the mesh's own space, and moved by the matrix instead of vertex by vertex.
            Matrix4f back = new Matrix4f(mat).invert();
            Matrix4f modelView = new Matrix4f(RenderSystem.getModelViewMatrix()).mul(mat);
            shader.safeGetUniform("InvPoseMat").set(new Matrix4f());
            mesh.blocks().draw(modelView, shader);
            mesh.tiles().draw(modelView, shader);
            shader.safeGetUniform("InvPoseMat").set(back);
        }
        // Cloth is thinner than the offset above: from behind, the picture would come through it.
        RenderSystem.enableCull();
        emit(mat, cloths);

        RenderSystem.polygonOffset(0.0F, 0.0F);
        RenderSystem.disablePolygonOffset();
        RenderSystem.depthMask(true);
        RenderSystem.defaultBlendFunc();
        RenderSystem.disableBlend();
    }

    private static void emit(Matrix4f mat, List<float[]> quads) {
        if (quads.isEmpty()) {
            return;
        }
        BufferUploader.drawWithShader(lay(mat, quads));
    }

    static BufferBuilder.RenderedBuffer lay(Matrix4f mat, List<float[]> quads) {
        BufferBuilder builder = Tesselator.getInstance().getBuilder();
        builder.begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_TEX_COLOR);
        for (float[] q : quads) {
            for (int i = 0; i < 4; i++) {
                int o = i * 6;
                float lum = Math.abs(q[o + 5]);
                // UV0 carries the face normal's x/y (full float precision); the normal's z sign
                // rides in the luminance slot's sign and z is recovered in the shader. Colour g
                // marks that sign for the shader (0 = negative z, 1 = positive).
                builder.vertex(mat, q[o], q[o + 1], q[o + 2])
                        .uv(q[o + 3], q[o + 4])
                        .color(lum, q[o + 5] < 0.0F ? 0.0F : 1.0F, 0.0F, 1.0F)
                        .endVertex();
            }
        }
        return builder.end();
    }

    /**
     * The white of every projection screen that hangs in this light. Kept out of the mesh, which is
     * only rebuilt now and then: the picture has to stay on cloth that is being rolled out.
     */
    private static List<float[]> cloths(ProjectorBlockEntity be, Vec3 lens, BlockPos anchor) {
        List<float[]> quads = new ArrayList<>();
        Matrix4f m = null;
        for (ProjectionScreenBlockEntity screen : ProjectionScreenBlockEntity.inClientLevel(be.getLevel())) {
            Vec3[] white = screen.whiteCorners(screen.shownOut(), SURFACE_EPSILON);
            Vec3 normal = Vec3.atLowerCornerOf(screen.facing().getNormal());
            if (white == null || normal.dot(lens.subtract(white[0])) <= 0.0
                    || white[0].add(white[2]).scale(0.5).distanceTo(lens) > be.getFar() + screen.pictureWidth()) {
                continue;
            }
            if (m == null) {
                m = projectorMatrix(be, lens.subtract(Vec3.atLowerCornerOf(anchor)));
            }
            emitQuad(quads, m, lens, anchor, white, normal, 0.0F, MAX_QUADS);
        }
        return quads;
    }

    // ------------------------------------------------------------------ optics

    static Vec3 lensDirection(ProjectorBlockEntity be) {
        return be.aim();
    }

    /**
     * The projector's full clip transform: keystone ∘ projection(+lens shift) ∘ view. A world
     * point through this and a perspective divide is a frame UV — the whole optical model in
     * one matrix.
     */
    static Matrix4f projectorMatrix(ProjectorBlockEntity be, Vec3 origin) {
        Vec3 dir = lensDirection(be);
        Vec3 up = Math.abs(dir.y) > 0.999 ? new Vec3(0, 0, 1) : new Vec3(0, 1, 0);

        Matrix4f view = new Matrix4f().lookAt(
                (float) origin.x, (float) origin.y, (float) origin.z,
                (float) (origin.x + dir.x), (float) (origin.y + dir.y), (float) (origin.z + dir.z),
                (float) up.x, (float) up.y, (float) up.z);

        Matrix4f proj = new Matrix4f().perspective(
                (float) Math.toRadians(be.getFov()), be.getAspect(), be.getNear(), be.getFar());
        // Lens shift: slide the frustum sideways without tilting it, exactly like the physical
        // control — implemented as an NDC translation folded into the projection.
        proj.m20(proj.m20() + be.getShiftH() * 1.0F);
        proj.m21(proj.m21() + be.getShiftV() * 1.0F);

        Matrix4f full = new Matrix4f(proj).mul(view);
        // Keystone: tilt the image plane. Adding x/y into w is the projective shear a real
        // keystone control performs; positive V squeezes the top, like aiming up at a wall.
        if (be.getKeystoneH() != 0.0F || be.getKeystoneV() != 0.0F) {
            Matrix4f key = new Matrix4f();
            key.m03(be.getKeystoneH());
            key.m13(be.getKeystoneV());
            full = key.mul(full, new Matrix4f());
        }
        return full;
    }

    /** World point → frame UV + depth; null when behind the lens or outside near/far. */
    private static float[] project(Matrix4f m, double x, double y, double z) {
        Vector4f v = new Vector4f((float) x, (float) y, (float) z, 1.0F);
        m.transform(v);
        if (v.w <= 1.0E-4F) {
            return null;
        }
        return new float[]{v.x / v.w * 0.5F + 0.5F, 0.5F - v.y / v.w * 0.5F, v.z / v.w};
    }

    // ------------------------------------------------------------------ drape mesh

    private static Mesh meshFor(ProjectorLight light, Level level) {
        ProjectorBlockEntity be = light.be;
        long now = System.currentTimeMillis();
        long rebuildMs = REBUILD_MS + (long) (Math.max(0.0, be.getFar() - 32.0F) * 12.0);
        Mesh old = light.mesh instanceof Mesh cached ? cached : null;
        if (old != null && light.meshRevision == be.clientRevision
                && old.lens().distanceTo(light.lens) < MOVE_REBUILD + be.getFar() * 0.01) {
            long age = now - light.meshBuiltAt;
            if (age < rebuildMs || age < rebuildMs * 2 && now - lastRefresh < REFRESH_GAP_MS && now >= lastRefresh) {
                return old;
            }
            lastRefresh = now;
        }
        // Stamp first: a 512 m cube walk used to outlast REBUILD_MS, so every frame
        // started another scan and the client froze.
        light.meshBuiltAt = now;
        Mesh before = old != null && light.meshRevision == be.clientRevision && old.lens().equals(light.lens) ? old : null;
        Mesh mesh = buildMesh(be, light.lens, light.moving ? MOVE_REBUILD + be.getFar() * 0.01 : 0.0, level, before);
        if (old != null) {
            boolean anchored = mesh.anchor().equals(old.anchor());
            mesh = new Mesh(mesh.blocks().insteadOf(old.blocks(), anchored), mesh.tiles().insteadOf(old.tiles(), anchored),
                    mesh.carved(), mesh.anchor(), mesh.lens());
        }
        light.mesh = mesh;
        light.meshRevision = be.clientRevision;
        return mesh;
    }

    /**
     * @param slack  how far the lens may travel before the next build; takes in faces it may reach by then
     * @param before the last mesh, if the projector has not changed since
     */
    private static Mesh buildMesh(ProjectorBlockEntity be, Vec3 origin, double slack, Level level, Mesh before) {
        BlockPos anchor = BlockPos.containing(origin);
        Matrix4f m = projectorMatrix(be, origin.subtract(Vec3.atLowerCornerOf(anchor)));
        Vec3 dir = lensDirection(be);
        double far = be.getFar();
        // Cone half-angle covering the frustum diagonal, with slack for shift/keystone.
        double halfDiag = Math.toRadians(be.getFov() * 0.5)
                * Math.sqrt(1.0 + be.getAspect() * be.getAspect());
        double coneAngle = Math.min(Math.PI * 0.49, halfDiag * 1.35
                + Math.abs(be.getShiftH()) * 0.5 + Math.abs(be.getShiftV()) * 0.5);
        double cosCone = Math.cos(coneAngle);

        Vec3 up = Math.abs(dir.y) > 0.999 ? new Vec3(0, 0, 1) : new Vec3(0, 1, 0);
        Vec3 right = dir.cross(up).normalize();
        Vec3 upv = right.cross(dir).normalize();
        double tanV = Math.tan(Math.toRadians(be.getFov() * 0.5));
        double tanH = tanV * be.getAspect();
        Vec3[] farCorners = frustumRect(origin, dir, right, upv, tanH, tanV, far,
                be.getShiftH(), be.getShiftV());
        int minX = Mth.floor(origin.x);
        int minY = Mth.floor(origin.y);
        int minZ = Mth.floor(origin.z);
        int maxX = minX;
        int maxY = minY;
        int maxZ = minZ;
        for (Vec3 c : farCorners) {
            minX = Math.min(minX, Mth.floor(c.x));
            minY = Math.min(minY, Mth.floor(c.y));
            minZ = Math.min(minZ, Mth.floor(c.z));
            maxX = Math.max(maxX, Mth.floor(c.x));
            maxY = Math.max(maxY, Mth.floor(c.y));
            maxZ = Math.max(maxZ, Mth.floor(c.z));
        }
        minX -= 2;
        minY = Math.max(level.getMinBuildHeight(), minY - 2);
        minZ -= 2;
        maxX += 2;
        maxY = Math.min(level.getMaxBuildHeight() - 1, maxY + 2);
        maxZ += 2;

        record Candidate(double dist2, BlockPos pos, Direction face) {
        }
        List<Candidate> candidates = new ArrayList<>(4096);
        record Tiles(double dist2, BlockPos pos) {
        }
        List<Tiles> tiles = new ArrayList<>();
        LittleTilesSurfaces littleTiles = LittleTilesSurfaces.in(level);
        double far2 = far * far;
        final int maxCandidates = MAX_FACES * 2;
        int minSection = level.getSectionIndex(minY);
        int maxSection = level.getSectionIndex(maxY);

        int cx0 = minX >> 4;
        int cz0 = minZ >> 4;
        int cx1 = maxX >> 4;
        int cz1 = maxZ >> 4;
        record ChunkCol(int cx, int cz, double dist2) {
        }
        List<ChunkCol> columns = new ArrayList<>();
        for (int cx = cx0; cx <= cx1; cx++) {
            for (int cz = cz0; cz <= cz1; cz++) {
                double mx = (cx << 4) + 8.0 - origin.x;
                double mz = (cz << 4) + 8.0 - origin.z;
                columns.add(new ChunkCol(cx, cz, mx * mx + mz * mz));
            }
        }
        columns.sort((a, b) -> Double.compare(a.dist2, b.dist2));

        BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
        for (ChunkCol col : columns) {
            if (candidates.size() >= maxCandidates) {
                break;
            }
            if (!aabbMayHitBeam(col.cx << 4, minY, col.cz << 4,
                    (col.cx << 4) + 16, maxY + 1, (col.cz << 4) + 16,
                    origin, dir, far2, cosCone)) {
                continue;
            }
            var chunk = level.getChunkSource().getChunk(col.cx, col.cz, false);
            if (chunk == null) {
                continue;
            }
            for (int si = Math.max(0, minSection);
                 si <= Math.min(chunk.getSections().length - 1, maxSection); si++) {
                if (candidates.size() >= maxCandidates) {
                    break;
                }
                var section = chunk.getSection(si);
                if (section.hasOnlyAir()) {
                    continue;
                }
                int baseY = level.getSectionYFromSectionIndex(si) << 4;
                int x0 = Math.max(minX, col.cx << 4);
                int x1 = Math.min(maxX, (col.cx << 4) + 15);
                int z0 = Math.max(minZ, col.cz << 4);
                int z1 = Math.min(maxZ, (col.cz << 4) + 15);
                int y0 = Math.max(minY, baseY);
                int y1 = Math.min(maxY, baseY + 15);
                if (y0 > y1 || !aabbMayHitBeam(x0, y0, z0, x1 + 1, y1 + 1, z1 + 1,
                        origin, dir, far2, cosCone)) {
                    continue;
                }
                for (int y = y0; y <= y1; y++) {
                    for (int z = z0; z <= z1; z++) {
                        for (int x = x0; x <= x1; x++) {
                            BlockState state = section.getBlockState(x & 15, y & 15, z & 15);
                            if (state.isAir()) {
                                continue;
                            }
                            p.set(x, y, z);
                            boolean carved = littleTiles != null && littleTiles.isTiles(state);
                            if (!carved && !state.isSolidRender(level, p)) {
                                continue;
                            }
                            double bx = x + 0.5 - origin.x;
                            double by = y + 0.5 - origin.y;
                            double bz = z + 0.5 - origin.z;
                            double d2 = bx * bx + by * by + bz * bz;
                            if (d2 > far2 || d2 < 1.0E-4) {
                                continue;
                            }
                            double invD = 1.0 / Math.sqrt(d2);
                            if ((bx * dir.x + by * dir.y + bz * dir.z) * invD < cosCone) {
                                continue;
                            }
                            if (carved) {
                                if (tiles.size() < MAX_TILE_BLOCKS) {
                                    tiles.add(new Tiles(d2, p.immutable()));
                                }
                                continue;
                            }
                            for (Direction face : Direction.values()) {
                                Vec3 n = Vec3.atLowerCornerOf(face.getNormal());
                                Vec3 c = new Vec3(x + 0.5 + n.x * 0.5, y + 0.5 + n.y * 0.5,
                                        z + 0.5 + n.z * 0.5);
                                if (n.dot(origin.subtract(c)) <= -slack) {
                                    continue;
                                }
                                BlockPos np = p.relative(face);
                                BlockState nb = level.getBlockState(np);
                                if (nb.isSolidRender(level, np)) {
                                    continue;
                                }
                                double fd = c.distanceToSqr(origin);
                                if (fd > 0.2) {
                                    candidates.add(new Candidate(fd, p.immutable(), face));
                                    if (candidates.size() >= maxCandidates) {
                                        break;
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
        candidates.sort((a, b) -> Double.compare(a.dist2, b.dist2));

        List<float[]> quads = new ArrayList<>();
        // The same slack as a share of the frame at a close wall; nearer than that it barely shows.
        float edge = (float) Math.min(1.0, slack / Math.max(1.0, 2.0 * tanV * Math.min(far, 4.0)));
        int rays = 0;
        for (Candidate cand : candidates) {
            if (rays >= MAX_FACES || quads.size() >= MAX_QUADS) {
                break;
            }
            rays++;
            Vec3 n = Vec3.atLowerCornerOf(cand.face.getNormal());
            // No CPU occlusion here any more: the shadow map resolves visibility per PIXEL on
            // the GPU, entities included. The mesh only has to offer every surface the beam
            // could reach; the depth compare decides what actually receives light.
            emitFace(quads, m, origin, anchor, cand.pos, cand.face, n, edge);
        }
        tiles.sort((a, b) -> Double.compare(a.dist2, b.dist2));
        List<Carved> carved = new ArrayList<>(tiles.size());
        for (Tiles block : tiles) {
            carved.add(new Carved(block.pos, littleTiles.faces(block.pos)));
        }
        Drape drape = before != null && same(carved, before.carved()) ? before.tiles()
                : new Drape(tileQuads(carved, m, origin, anchor, slack, edge));
        if (quads.isEmpty() && !candidates.isEmpty()) {
            com.mojang.logging.LogUtils.getLogger().info(
                    "[ndidisplays] projector at {}: {} candidate faces, all rejected — check aim/occlusion",
                    be.getBlockPos(), candidates.size());
        }
        return new Mesh(new Drape(quads), drape, carved, anchor, origin);
    }

    private static boolean same(List<Carved> now, List<Carved> before) {
        if (now.size() != before.size()) {
            return false;
        }
        for (int i = 0; i < now.size(); i++) {
            if (!now.get(i).same(before.get(i))) {
                return false;
            }
        }
        return true;
    }

    private static List<float[]> tileQuads(List<Carved> carved, Matrix4f m, Vec3 origin, BlockPos anchor,
                                           double slack, float edge) {
        List<float[]> quads = new ArrayList<>();
        for (Carved block : carved) {
            for (float[] q : block.faces()) {
                Vec3 n = new Vec3(q[12], q[13], q[14]);
                Vec3 off = Vec3.atLowerCornerOf(block.pos()).add(n.scale(SURFACE_EPSILON));
                if (n.dot(origin.subtract(off.add(q[0], q[1], q[2]))) <= -slack) {
                    continue;
                }
                Vec3[] corners = new Vec3[4];
                for (int i = 0; i < 4; i++) {
                    corners[i] = off.add(q[i * 3], q[i * 3 + 1], q[i * 3 + 2]);
                }
                emitQuad(quads, m, origin, anchor, corners, n, edge, MAX_TILE_QUADS);
            }
        }
        return quads;
    }

    /** Conservative cone vs AABB: skip chunks / sections the beam cannot reach. */
    private static boolean aabbMayHitBeam(double minX, double minY, double minZ,
                                          double maxX, double maxY, double maxZ,
                                          Vec3 origin, Vec3 dir, double far2, double cosCone) {
        double px = Mth.clamp(origin.x, minX, maxX);
        double py = Mth.clamp(origin.y, minY, maxY);
        double pz = Mth.clamp(origin.z, minZ, maxZ);
        double dx = px - origin.x;
        double dy = py - origin.y;
        double dz = pz - origin.z;
        if (dx * dx + dy * dy + dz * dz > far2) {
            return false;
        }
        double cx = (minX + maxX) * 0.5 - origin.x;
        double cy = (minY + maxY) * 0.5 - origin.y;
        double cz = (minZ + maxZ) * 0.5 - origin.z;
        double v2 = cx * cx + cy * cy + cz * cz;
        if (v2 < 1.0e-4) {
            return true;
        }
        double axial = cx * dir.x + cy * dir.y + cz * dir.z;
        double rx = (maxX - minX) * 0.5;
        double ry = (maxY - minY) * 0.5;
        double rz = (maxZ - minZ) * 0.5;
        double rad = Math.sqrt(rx * rx + ry * ry + rz * rz);
        if (axial < -rad) {
            return false;
        }
        double tanHalf = Math.sqrt(Math.max(0.0, 1.0 - cosCone * cosCone))
                / Math.max(1.0e-4, cosCone);
        double limit = Math.max(0.0, axial) * tanHalf + rad;
        return v2 - axial * axial <= limit * limit;
    }

    /**
     * One face → one or more drape quads with per-vertex projector UVs, subdivided while its
     * projected span is large enough for affine interpolation to visibly disagree with the true
     * perspective.
     */
    private static void emitFace(List<float[]> quads, Matrix4f m, Vec3 origin, BlockPos anchor,
                                 BlockPos pos, Direction face, Vec3 n, float edge) {
        Vec3[] corners = faceCorners(pos, face, n);
        emitQuad(quads, m, origin, anchor, corners, n, edge, MAX_QUADS);
    }

    private static void emitQuad(List<float[]> quads, Matrix4f m, Vec3 origin, BlockPos anchor,
                                 Vec3[] c, Vec3 n, float edge, int limit) {
        if (quads.size() >= limit) {
            return;
        }
        // Frame cull only: UVs and occlusion are both per-fragment now. A face is dropped only
        // when every corner projects cleanly outside the same edge of the frame; anything
        // ambiguous (a corner behind the lens, a straddling face) is kept and the shader
        // discards the pixels that miss.
        boolean allValid = true;
        boolean allLeft = true;
        boolean allRight = true;
        boolean allAbove = true;
        boolean allBelow = true;
        for (int i = 0; i < 4; i++) {
            float[] uv = project(m, c[i].x - anchor.getX(), c[i].y - anchor.getY(),
                    c[i].z - anchor.getZ());
            if (uv == null) {
                allValid = false;
                break;
            }
            allLeft &= uv[0] < -edge;
            allRight &= uv[0] > 1.0F + edge;
            allAbove &= uv[1] < -edge;
            allBelow &= uv[1] > 1.0F + edge;
        }
        if (allValid && (allLeft || allRight || allAbove || allBelow)) {
            return;
        }
        // Incidence shading, heavily softened: enough angle cue to read as light on geometry
        // without making grazing floors unreadable. The uv slots carry the face normal's x/y;
        // z rides along in slot 5's fractional packing below.
        Vec3 toLens = origin.subtract(c[0].add(c[2]).scale(0.5)).normalize();
        float lum = 0.78F + 0.22F * (float) Math.max(0.0, n.dot(toLens));
        float[] q = new float[24];
        for (int i = 0; i < 4; i++) {
            int o = i * 6;
            q[o] = (float) (c[i].x - anchor.getX());
            q[o + 1] = (float) (c[i].y - anchor.getY());
            q[o + 2] = (float) (c[i].z - anchor.getZ());
            q[o + 3] = (float) n.x;
            q[o + 4] = (float) n.y;
            q[o + 5] = lum * (n.z < 0.0 ? -1.0F : 1.0F);
        }
        quads.add(q);
    }

    private static Vec3[] faceCorners(BlockPos pos, Direction face, Vec3 n) {
        Vec3 centre = Vec3.atCenterOf(pos).add(n.scale(0.5 + SURFACE_EPSILON));
        Vec3 u;
        Vec3 v;
        if (face.getAxis() == Direction.Axis.Y) {
            u = new Vec3(0.5, 0, 0);
            v = new Vec3(0, 0, 0.5);
        } else {
            u = new Vec3(-n.z * 0.5, 0, n.x * 0.5);
            v = new Vec3(0, 0.5, 0);
        }
        return new Vec3[]{
                centre.subtract(u).subtract(v),
                centre.add(u).subtract(v),
                centre.add(u).add(v),
                centre.subtract(u).add(v),
        };
    }

    // ------------------------------------------------------------------ the visible beam

    /** The shadow map and how to look things up in it, the same for the picture and the beam. */
    private static void shadow(ShaderInstance program, Mesh mesh, ProjectorShadows.Shadow shadow) {
        boolean shadowed = shadow.ready;
        if (shadowed) {
            Vec3 off = Vec3.atLowerCornerOf(mesh.anchor()).subtract(shadow.origin);
            program.safeGetUniform("ShadowMat").set(new Matrix4f(shadow.matrix)
                    .translate((float) off.x, (float) off.y, (float) off.z));
            RenderSystem.setShaderTexture(1, shadow.depth());
        }
        program.safeGetUniform("ShadowParams").set(ProjectorShadows.BIAS,
                1.0F / Math.max(1, shadow.size()), shadowed ? 1.0F : 0.0F, shadow.farPlane);
    }

    private static final int[][] FRUSTUM_FACES = {{0, 1, 2, 3}, {4, 5, 6, 7}, {0, 1, 5, 4}, {1, 2, 6, 5},
            {2, 3, 7, 6}, {3, 0, 4, 7}};

    /**
     * The light in the air between the lens and the wall: one draw of the
     * frustum's hull, in which the shader follows every line of sight through the haze. It colours
     * the light from the picture, leaves out what the shadow map says is behind something, and stops
     * at the depth of the room. Adding it up inside the shader keeps it exact: as a stack of faint
     * layers it was rounded to whole steps of the screen's colours, layer by layer.
     */
    private static void drawBeam(ProjectorBlockEntity be, Vec3 lens, BlockPos anchor, int texture,
                                 java.util.function.Consumer<ShaderInstance> shadowUniforms, PoseStack poseStack) {
        ShaderInstance beam = ClientSetup.beamShader;
        if (beam == null || be.getLevel() == null || !ClientConfig.projectorBeam()) {
            return;
        }
        Vec3 dir = lensDirection(be);
        Vec3 up = Math.abs(dir.y) > 0.999 ? new Vec3(0, 0, 1) : new Vec3(0, 1, 0);
        Vec3 right = dir.cross(up).normalize();
        Vec3 upv = right.cross(dir).normalize();
        double tanV = Math.tan(Math.toRadians(be.getFov() * 0.5));
        double tanH = tanV * be.getAspect();

        // No further than the light goes, so the steps are spent where there is something to see.
        double reach = Math.min(be.getFar(), 48.0);
        double hit = 1.0;
        double clear = ProjectorLight.clearOfBody(be) + 0.15;
        Vec3 world = Vec3.atLowerCornerOf(anchor).add(lens);
        Vec3[] ends = frustumRect(world, dir, right, upv, tanH * 0.9, tanV * 0.9, reach, be.getShiftH(), be.getShiftV());
        for (int i = 0; i < 5 && hit < reach; i++) {
            Vec3 end = i == 4 ? world.add(dir.scale(reach)) : ends[i];
            Vec3 start = world.add(end.subtract(world).normalize().scale(clear));
            var ray = be.getLevel().clip(new net.minecraft.world.level.ClipContext(start, end,
                    net.minecraft.world.level.ClipContext.Block.COLLIDER,
                    net.minecraft.world.level.ClipContext.Fluid.NONE, null));
            hit = Math.max(hit, ray.getLocation().subtract(world).dot(dir) + 1.5);
        }
        double far = Math.min(reach, hit);

        // keystone bends the frustum; a margin takes the bend in and the shader trims to the frame
        double margin = 1.0 + 1.5 * (Math.abs(be.getKeystoneH()) + Math.abs(be.getKeystoneV()));
        Matrix4f pose = poseStack.last().pose();
        Vector3f[] corners = new Vector3f[8];
        Vector3f middle = new Vector3f();
        for (int i = 0; i < 8; i++) {
            double at = i < 4 ? 0.02 : far + 0.05;
            Vec3 c = frustumRect(lens, dir, right, upv, tanH * margin, tanV * margin, at,
                    (float) (be.getShiftH() / margin), (float) (be.getShiftV() / margin))[i % 4];
            corners[i] = pose.transformPosition(new Vector3f((float) c.x, (float) c.y, (float) c.z));
            middle.add(corners[i]);
        }
        middle.div(8.0F);

        // The far sides of the hull only: each pixel once, also with the viewer inside. The shader
        // follows the line of sight through the beam itself.
        BufferBuilder builder = Tesselator.getInstance().getBuilder();
        builder.begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION);
        for (int[] f : FRUSTUM_FACES) {
            Vector3f a = corners[f[0]];
            Vector3f normal = new Vector3f(corners[f[1]]).sub(a).cross(new Vector3f(corners[f[2]]).sub(a));
            boolean outward = normal.dot(new Vector3f(a).sub(middle)) > 0.0F;
            for (int i = 0; i < 4; i++) {
                Vector3f c = corners[f[outward ? 3 - i : i]];
                builder.vertex(c.x, c.y, c.z).endVertex();
            }
        }

        Matrix4f toLocal = new Matrix4f(pose).invert();
        int depth = SceneDepth.copy();
        beam.safeGetUniform("InvPoseMat").set(toLocal);
        beam.safeGetUniform("ProjectorMat").set(projectorMatrix(be, lens));
        beam.safeGetUniform("ProjParams").set(be.getBrightness(), be.getFeather(), (float) be.getTestPattern(), 1.0F);
        beam.safeGetUniform("LensPos").set((float) lens.x, (float) lens.y, (float) lens.z, 0.0F);
        beam.safeGetUniform("BeamDir").set((float) dir.x, (float) dir.y, (float) dir.z, (float) far);
        beam.safeGetUniform("BeamParams").set(switch (ClientConfig.beamDetail()) {
                    case LOW -> 14.0F;
                    case MEDIUM -> 20.0F;
                    case HIGH -> 28.0F;
                    case ULTRA -> 44.0F;
                },
                (float) (net.minecraft.Util.getMillis() % 3_600_000L) / 1000.0F, (float) reach, 0.0F);
        shadowUniforms.accept(beam);

        RenderSystem.setShader(() -> beam);
        RenderSystem.setShaderTexture(0, texture);
        RenderSystem.setShaderTexture(2, depth);
        RenderSystem.setShaderTexture(3, HazeNoise.texture());
        // the shader compares depths itself, along the whole line of sight
        RenderSystem.disableDepthTest();
        RenderSystem.depthMask(false);
        RenderSystem.enableBlend();
        RenderSystem.blendFunc(com.mojang.blaze3d.platform.GlStateManager.SourceFactor.ONE,
                com.mojang.blaze3d.platform.GlStateManager.DestFactor.ONE);
        RenderSystem.enableCull();
        BufferUploader.drawWithShader(builder.end());
        RenderSystem.enableDepthTest();
        RenderSystem.depthMask(true);
        RenderSystem.disableBlend();
        RenderSystem.defaultBlendFunc();
    }

    // ------------------------------------------------------------------ calibration frustum

    private static void drawFrustum(ProjectorBlockEntity be, Vec3 origin, PoseStack poseStack,
                                    MultiBufferSource buffers) {
        Vec3 dir = lensDirection(be);
        Vec3 up = Math.abs(dir.y) > 0.999 ? new Vec3(0, 0, 1) : new Vec3(0, 1, 0);
        Vec3 right = dir.cross(up).normalize();
        Vec3 upv = right.cross(dir).normalize();

        double tanV = Math.tan(Math.toRadians(be.getFov() * 0.5));
        double tanH = tanV * be.getAspect();
        VertexConsumer lines = buffers.getBuffer(RenderType.lines());
        Matrix4f mat = poseStack.last().pose();

        Vec3[] nearC = frustumRect(origin, dir, right, upv, tanH, tanV, be.getNear(),
                be.getShiftH(), be.getShiftV());
        Vec3[] farC = frustumRect(origin, dir, right, upv, tanH, tanV, be.getFar(),
                be.getShiftH(), be.getShiftV());
        for (int i = 0; i < 4; i++) {
            line(lines, mat, nearC[i], nearC[(i + 1) % 4]);
            line(lines, mat, farC[i], farC[(i + 1) % 4]);
            line(lines, mat, nearC[i], farC[i]);
        }
        // Aim ray through the frame centre — the crosshair of the rig.
        line(lines, mat, origin, origin.add(dir.scale(be.getFar())));
    }

    private static Vec3[] frustumRect(Vec3 origin, Vec3 dir, Vec3 right, Vec3 up,
                                      double tanH, double tanV, double dist,
                                      float shiftH, float shiftV) {
        Vec3 centre = origin.add(dir.scale(dist))
                .add(right.scale(shiftH * tanH * dist))
                .add(up.scale(shiftV * tanV * dist));
        Vec3 r = right.scale(tanH * dist);
        Vec3 u = up.scale(tanV * dist);
        return new Vec3[]{
                centre.subtract(r).subtract(u),
                centre.add(r).subtract(u),
                centre.add(r).add(u),
                centre.subtract(r).add(u),
        };
    }

    private static void line(VertexConsumer lines, Matrix4f mat, Vec3 a, Vec3 b) {
        Vec3 d = b.subtract(a).normalize();
        lines.vertex(mat, (float) a.x, (float) a.y, (float) a.z)
                .color(0.2F, 1.0F, 0.5F, 0.7F)
                .normal((float) d.x, (float) d.y, (float) d.z)
                .endVertex();
        lines.vertex(mat, (float) b.x, (float) b.y, (float) b.z)
                .color(0.2F, 1.0F, 0.5F, 0.7F)
                .normal((float) d.x, (float) d.y, (float) d.z)
                .endVertex();
    }

    @Override
    public boolean shouldRenderOffScreen(ProjectorBlockEntity be) {
        return true;
    }

    @Override
    public int getViewDistance() {
        return 128;
    }
}
