package dev.nano.ndidisplays.client.render;

import com.mojang.blaze3d.vertex.PoseStack;
import dev.nano.ndidisplays.NdiDisplays;
import dev.nano.ndidisplays.block.ProjectorBlockEntity;
import dev.nano.ndidisplays.compat.concertstage.CscLifts;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * The light of one projector: where its lens is, the surfaces it falls on, and its shadow map.
 *
 * <p>Kept apart from the block entity because a projector on a Concert Stage truss does not stay one
 * block entity. When the truss moves, the block leaves the world; Concert Stage draws a stand-in
 * that it replaces at every block boundary, and only while the truss itself is in view; then the
 * block comes back somewhere else, as a new one. The light is handed from each to the next, follows
 * the rig at its exact height, and is drawn whether or not the truss is on screen: somebody watching
 * the projection is usually looking away from the projector.
 */
@Mod.EventBusSubscriber(modid = NdiDisplays.MODID, value = Dist.CLIENT)
public final class ProjectorLight {

    /** How long a light whose projector just went away waits for it to turn up elsewhere. */
    private static final long HANDOVER_MS = 1000L;
    private static final double HANDOVER_DISTANCE = 2.5;

    private record Seat(int entity, BlockPos rel) {
    }

    private static final Map<BlockPos, ProjectorLight> PLACED = new HashMap<>();
    private static final Map<Seat, ProjectorLight> RIDING = new HashMap<>();
    private static final List<ProjectorLight> WAITING = new ArrayList<>();
    private static final Map<Integer, Integer> RIG_REVISIONS = new HashMap<>();
    private static List<Entity> rigs = List.of();
    private static ClientLevel level;

    ProjectorBlockEntity be;
    Vec3 lens;
    boolean moving;
    private CompoundTag config;
    private long waitingSince;

    /** Owned by {@link ProjectorRenderer}. */
    Object mesh;
    int meshRevision = -1;
    long meshBuiltAt;
    /** Owned by {@link ProjectorShadows}. */
    ProjectorShadows.Shadow shadow;

    private ProjectorLight() {
    }

    private void feed(ProjectorBlockEntity from, Vec3 at) {
        if (be != from) {
            CompoundTag now = from.saveWithoutMetadata();
            if (be != null && now.equals(config) && meshRevision == be.clientRevision) {
                meshRevision = from.clientRevision; // same optics: what was computed still holds
            } else {
                meshRevision = -1;
            }
            be = from;
            config = now;
        }
        lens = at;
    }

    /** Every projector on a moving rig, and where its lens is now. */
    public static void forEachRiding(java.util.function.BiConsumer<ProjectorBlockEntity, Vec3> action) {
        RIDING.values().forEach(light -> action.accept(light.be, light.lens));
    }

    /** The light of a projector standing in the world; null when this is only a stand-in for one. */
    static ProjectorLight of(ProjectorBlockEntity be) {
        BlockPos pos = be.getBlockPos();
        if (be.isRemoved() || be.getLevel() == null || be.getLevel().getBlockEntity(pos) != be) {
            return null;
        }
        Vec3 at = Vec3.atLowerCornerOf(pos).add(be.lens());
        ProjectorLight light = PLACED.get(pos);
        if (light == null) {
            light = takeOver(be, at);
            PLACED.put(pos.immutable(), light);
        }
        light.moving = false;
        light.feed(be, at);
        return light;
    }

    /** Another mod drawing a projector of its own making: lit on the spot, nothing kept. */
    static ProjectorLight standIn(ProjectorBlockEntity be) {
        ProjectorLight light = be.clientLight instanceof ProjectorLight own ? own : new ProjectorLight();
        be.clientLight = light;
        light.feed(be, Vec3.atLowerCornerOf(be.getBlockPos()).add(be.lens()));
        return light;
    }

    /** A light left behind near here by a projector with the same settings, or a new one. */
    private static ProjectorLight takeOver(ProjectorBlockEntity be, Vec3 at) {
        if (!WAITING.isEmpty()) {
            CompoundTag config = be.saveWithoutMetadata();
            ProjectorLight nearest = null;
            for (ProjectorLight light : WAITING) {
                if (config.equals(light.config) && light.lens.distanceTo(at) < HANDOVER_DISTANCE
                        && (nearest == null || light.lens.distanceToSqr(at) < nearest.lens.distanceToSqr(at))) {
                    nearest = light;
                }
            }
            if (nearest != null) {
                WAITING.remove(nearest);
                return nearest;
            }
        }
        return new ProjectorLight();
    }

    private static void putDown(ProjectorLight light) {
        if (light.be != null) {
            light.config = light.be.saveWithoutMetadata();
            light.waitingSince = System.currentTimeMillis();
            WAITING.add(light);
        }
    }

    static void clearAll() {
        PLACED.clear();
        RIDING.clear();
        WAITING.clear();
        RIG_REVISIONS.clear();
        rigs = List.of();
        level = null;
    }

    @SubscribeEvent
    public static void onClientTick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END) {
            return;
        }
        ClientLevel now = Minecraft.getInstance().level;
        if (now != level) {
            clearAll();
            level = now;
        }
        if (now == null) {
            return;
        }
        if (!CscLifts.available()) {
            PLACED.values().removeIf(light -> light.be.isRemoved());
            return;
        }
        List<Entity> found = new ArrayList<>();
        for (Entity entity : now.entitiesForRendering()) {
            if (CscLifts.isLift(entity)) {
                found.add(entity);
            }
        }
        rigs = found;
    }

    /** Puts down the lights of projectors that left, and picks up those that arrived on a rig. */
    private static void follow() {
        Iterator<ProjectorLight> placed = PLACED.values().iterator();
        while (placed.hasNext()) {
            ProjectorLight light = placed.next();
            if (light.be.isRemoved()) {
                placed.remove();
                putDown(light);
            }
        }
        Set<Integer> here = new HashSet<>();
        for (Entity rig : rigs) {
            if (rig.isRemoved()) {
                continue;
            }
            here.add(rig.getId());
            int revision = CscLifts.revision(rig);
            if (Integer.valueOf(revision).equals(RIG_REVISIONS.put(rig.getId(), revision))) {
                continue;
            }
            List<CscLifts.Carried> heads = CscLifts.carried(rig, NdiDisplays.PROJECTOR.get());
            heads.addAll(CscLifts.carried(rig, NdiDisplays.CLASSROOM_PROJECTOR.get()));
            for (CscLifts.Carried block : heads) {
                Seat seat = new Seat(rig.getId(), block.rel());
                if (BlockEntity.loadStatic(BlockPos.containing(rig.position()).offset(block.rel()),
                        block.state(), block.tag()) instanceof ProjectorBlockEntity be) {
                    be.setLevel(rig.level());
                    Vec3 at = seat(rig, block.rel(), 1.0F).add(be.lens());
                    ProjectorLight light = RIDING.get(seat);
                    if (light == null) {
                        light = takeOver(be, at);
                        RIDING.put(seat, light);
                    }
                    light.moving = true;
                    light.feed(be, at);
                }
            }
        }
        RIG_REVISIONS.keySet().retainAll(here);
        Iterator<Map.Entry<Seat, ProjectorLight>> riding = RIDING.entrySet().iterator();
        while (riding.hasNext()) {
            Map.Entry<Seat, ProjectorLight> entry = riding.next();
            if (!here.contains(entry.getKey().entity())) {
                riding.remove();
                putDown(entry.getValue());
            }
        }
    }

    /** How far the light travels from the glass before it is out of the projector's own block. */
    static double clearOfBody(ProjectorBlockEntity be) {
        if (be.isClassroom()) {
            return 0.05; // a small case behind the lens, and on a pole nowhere near its block
        }
        Vec3 at = be.lens().subtract(0.5, 0.5, 0.5);
        Vec3 dir = be.aim();
        return Math.min(exit(at.x, dir.x), Math.min(exit(at.y, dir.y), exit(at.z, dir.z)));
    }

    private static double exit(double at, double way) {
        return Math.abs(way) < 1.0E-6 ? Double.MAX_VALUE : (0.5 - at * Math.signum(way)) / Math.abs(way);
    }

    private static Vec3 seat(Entity rig, BlockPos rel, float partial) {
        return new Vec3(Mth.lerp(partial, rig.xOld, rig.getX()) + rel.getX(),
                Mth.lerp(partial, rig.yOld, rig.getY()) + rel.getY(),
                Mth.lerp(partial, rig.zOld, rig.getZ()) + rel.getZ());
    }

    @SubscribeEvent
    public static void onStage(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_BLOCK_ENTITIES || level == null
                || !CscLifts.available() || ProjectorShadows.inDepthPass) {
            return;
        }
        follow();
        if (RIDING.isEmpty() && WAITING.isEmpty()) {
            return;
        }
        long now = System.currentTimeMillis();
        PoseStack pose = event.getPoseStack();
        Vec3 camera = event.getCamera().getPosition();
        MultiBufferSource.BufferSource buffers = Minecraft.getInstance().renderBuffers().bufferSource();
        SceneDepth.shared(true);
        for (Map.Entry<Seat, ProjectorLight> entry : RIDING.entrySet()) {
            Entity rig = level.getEntity(entry.getKey().entity());
            ProjectorLight light = entry.getValue();
            if (rig != null) {
                light.lens = seat(rig, entry.getKey().rel(), event.getPartialTick()).add(light.be.lens());
            }
            ProjectorRenderer.draw(light, pose, camera, buffers);
        }
        // No rig about: nothing to hand over to, the projector was simply taken down.
        long patience = rigs.isEmpty() ? HANDOVER_MS / 4 : HANDOVER_MS;
        WAITING.removeIf(light -> now - light.waitingSince
                // Put back, only not drawn yet: its chunk is still being rebuilt.
                > (level.getBlockEntity(BlockPos.containing(
                        light.lens.subtract(light.be.lens()).add(0.5, 0.5, 0.5))) instanceof ProjectorBlockEntity
                        ? HANDOVER_MS : patience));
        for (ProjectorLight light : WAITING) {
            ProjectorRenderer.draw(light, pose, camera, buffers);
        }
        SceneDepth.shared(false);
        buffers.endBatch(RenderType.lines());
    }
}
