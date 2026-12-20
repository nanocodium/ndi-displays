package dev.nano.ndidisplays.client;

import com.mojang.logging.LogUtils;
import it.unimi.dsi.fastutil.objects.ObjectArrayList;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.ViewArea;
import net.minecraft.client.renderer.chunk.ChunkRenderDispatcher.RenderChunk;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.SectionPos;
import net.minecraft.util.Mth;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import org.slf4j.Logger;

import java.lang.reflect.Constructor;
import java.util.Arrays;
import java.util.IdentityHashMap;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * The sections one viewpoint can see, kept from frame to frame.
 *
 * Vanilla only works this out for the player, so a camera aimed at something the player's view had
 * not reached drew nothing but sky. This is the same walk from the camera's own eye: outwards
 * section by section, never through one whose blocks close off the way. What it finds holds until
 * the camera enters another section or the world is rebuilt somewhere, so a camera standing still
 * costs next to nothing to cull, and draws nothing that is behind a wall.
 *
 * Sections not built yet count as open and are part of the set: being in it is what gets them
 * built, and nobody knows yet what they hide.
 */
final class CameraChunks {

    private static final Logger LOGGER = LogUtils.getLogger();
    private static final Direction[] DIRECTIONS = Direction.values();

    /** Goes up whenever a section has been built. */
    static final AtomicInteger BUILT = new AtomicInteger();

    /** Longest a set is kept: a section that held nothing may have been given something since. */
    private static final double KEEP_SECONDS = 0.5;
    /** Shortest, while the world around is being rebuilt. */
    private static final double KEEP_WHILE_BUILDING = 0.1;

    /** A finished walk and what it was made for. */
    private record Walk(LevelRenderer.RenderChunkStorage storage, ViewArea area, BlockPos cell, boolean inBlock,
                        double reach, int playerX, int playerZ, int built, double madeAt) {
    }

    private static final ExecutorService WALKER = Executors.newSingleThreadExecutor(task -> {
        Thread thread = new Thread(task, "NDI-Camera-View");
        thread.setDaemon(true);
        return thread;
    });

    private Walk walk;
    private Future<Walk> next;

    /**
     * Null when there is nothing to draw, or no way to tell: the player's own set is used then.
     *
     * A new walk is done on the side and the last one used until it is there, a frame or two late;
     * only the first, and one after a jump, are waited for.
     */
    LevelRenderer.RenderChunkStorage at(LevelRenderer lr, Level level, Vec3 eye, double reach, double now) {
        ViewArea area = lr.viewArea;
        if (area == null) {
            return null;
        }
        if (next != null && next.isDone()) {
            walk = finished(next, walk);
            next = null;
        }
        BlockPos cell = BlockPos.containing(eye);
        boolean inBlock = level.getBlockState(cell).isSolidRender(level, cell);
        int version = BUILT.get();
        Walk last = walk;
        boolean same = last != null && last.area == area && last.inBlock == inBlock && last.reach == reach
                && SectionPos.asLong(last.cell) == SectionPos.asLong(cell)
                && last.playerX == lr.lastCameraChunkX && last.playerZ == lr.lastCameraChunkZ;
        double age = last == null ? 0 : now - last.madeAt;
        if (same && age >= 0 && age < (version == last.built ? KEEP_SECONDS : KEEP_WHILE_BUILDING)) {
            return last.storage;
        }
        int playerX = lr.lastCameraChunkX;
        int playerZ = lr.lastCameraChunkZ;
        java.util.function.Supplier<Walk> make = () -> new Walk(make(area, level, eye, cell, inBlock, reach),
                area, cell, inBlock, reach, playerX, playerZ, version, now);
        if (last == null || last.area != area || !last.cell.closerThan(cell, 32)) {
            next = null;
            walk = make.get();
            return walk.storage;
        }
        if (next == null) {
            next = WALKER.submit(make::get);
        }
        return last.storage;
    }

    private static Walk finished(Future<Walk> done, Walk otherwise) {
        try {
            return done.get();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        } catch (ExecutionException e) {
            LOGGER.warn("Working out what a camera sees failed", e.getCause());
        }
        return otherwise;
    }

    private record Aim(LevelRenderer.RenderChunkStorage storage, Vec3 eye, float yaw, float pitch, float fov,
                       double aspect) {
    }

    private Aim aim;
    private final ObjectArrayList<LevelRenderer.RenderChunkInfo> inFrame = new ObjectArrayList<>();

    /** Puts back what was in the frame last time, if it is still the same frame. */
    boolean reuseFrame(LevelRenderer lr, LevelRenderer.RenderChunkStorage storage, Vec3 eye, float yaw, float pitch,
                       float fov, double aspect) {
        Aim now = new Aim(storage, eye, yaw, pitch, fov, aspect);
        if (storage == null || !now.equals(aim)) {
            aim = now;
            return false;
        }
        lr.renderChunksInFrustum.clear();
        lr.renderChunksInFrustum.addAll(inFrame);
        return true;
    }

    void keepFrame(LevelRenderer lr) {
        inFrame.clear();
        inFrame.addAll(lr.renderChunksInFrustum);
    }

    void forgetFrame() {
        aim = null;
    }

    // Scratch for the walk; under the lock of make().
    private static int[] queue = new int[0];
    private static byte[] from = new byte[0];
    private static byte[] went = new byte[0];
    private static boolean[] seen = new boolean[0];

    private static synchronized LevelRenderer.RenderChunkStorage make(ViewArea area, Level level, Vec3 eye, BlockPos cell,
                                                         boolean inBlock, double reach) {
        RenderChunk[] chunks = area.chunks;
        int tall = level.getSectionsCount();
        int wide = (int) Math.round(Math.sqrt(chunks.length / (double) tall));
        if (queue.length < chunks.length) {
            queue = new int[chunks.length];
            from = new byte[chunks.length];
            went = new byte[chunks.length];
            seen = new boolean[chunks.length];
        }
        int found = 0;
        int floor = level.getMinBuildHeight();
        int start = wide * wide * tall != chunks.length || inBlock ? -1
                : index(chunks, cell.getX() & ~15, cell.getY() & ~15, cell.getZ() & ~15, wide, tall, floor);
        if (start < 0) {
            // Outside the loaded world, or inside a block: no telling what shows.
            for (int i = 0; i < chunks.length; i++) {
                if (chunks[i] != null) {
                    queue[found++] = i;
                }
            }
        } else {
            Arrays.fill(seen, 0, chunks.length, false);
            queue[found++] = start;
            seen[start] = true;
            from[start] = 0;
            went[start] = 0;
            for (int next = 0; next < found; next++) {
                int i = queue[next];
                RenderChunk chunk = chunks[i];
                BlockPos origin = chunk.getOrigin();
                var compiled = chunk.getCompiledChunk();
                boolean open = from[i] == 0 || compiled == net.minecraft.client.renderer.chunk.ChunkRenderDispatcher
                        .CompiledChunk.UNCOMPILED;
                for (Direction out : DIRECTIONS) {
                    if ((went[i] & 1 << out.getOpposite().ordinal()) != 0) {
                        continue; // a line of sight does not turn back on itself
                    }
                    if (!open && !seesThrough(compiled, from[i], out)) {
                        continue;
                    }
                    int n = index(chunks, origin.getX() + out.getStepX() * 16, origin.getY() + out.getStepY() * 16,
                            origin.getZ() + out.getStepZ() * 16, wide, tall, floor);
                    if (n < 0) {
                        continue;
                    }
                    if (seen[n]) {
                        from[n] |= (byte) (1 << out.ordinal());
                        continue;
                    }
                    seen[n] = true;
                    from[n] = (byte) (1 << out.ordinal());
                    went[n] = (byte) (went[i] | 1 << out.ordinal());
                    queue[found++] = n;
                }
            }
        }

        double limit = reach + 14.0; // half a section's diagonal
        long[] order = new long[found];
        int drawable = 0;
        for (int q = 0; q < found; q++) {
            RenderChunk chunk = chunks[queue[q]];
            // Empty and not dirty: nothing to draw and nothing worth building. Block entities count
            // as something: a screen hung in mid-air is alone in its section.
            var compiled = chunk.getCompiledChunk();
            if (compiled.hasNoRenderableLayers() && compiled.getRenderableBlockEntities().isEmpty()
                    && !chunk.isDirty()) {
                continue;
            }
            BlockPos o = chunk.getOrigin();
            double dx = o.getX() + 8 - eye.x;
            double dy = o.getY() + 8 - eye.y;
            double dz = o.getZ() + 8 - eye.z;
            double d = dx * dx + dy * dy + dz * dz;
            if (d > limit * limit) {
                continue;
            }
            // Nearest first, as vanilla keeps it: the translucent pass walks it backwards.
            order[drawable++] = (long) Math.min(d, Integer.MAX_VALUE) << 32 | queue[q];
        }
        var ctor = constructor();
        if (drawable == 0 || ctor == null) {
            return null;
        }
        Arrays.sort(order, 0, drawable);
        if (area != nodesOwner) {
            NODES.clear();
            nodesOwner = area;
        }
        LevelRenderer.RenderChunkStorage storage = new LevelRenderer.RenderChunkStorage(chunks.length);
        try {
            for (int k = 0; k < drawable; k++) {
                RenderChunk chunk = chunks[(int) order[k]];
                var node = NODES.get(chunk);
                if (node == null) {
                    node = ctor.newInstance(chunk, null, 0);
                    NODES.put(chunk, node);
                }
                storage.renderChunks.add(node);
            }
        } catch (ReflectiveOperationException e) {
            LOGGER.warn("Could not build a camera chunk set; captures keep the player's visibility", e);
            return null;
        }
        return storage;
    }

    /** Whether light entering through any of the faces in {@code from} can leave through {@code out}. */
    private static boolean seesThrough(
            net.minecraft.client.renderer.chunk.ChunkRenderDispatcher.CompiledChunk compiled, int from, Direction out) {
        for (Direction in : DIRECTIONS) {
            if ((from & 1 << in.ordinal()) != 0 && compiled.facesCanSeeEachother(in.getOpposite(), out)) {
                return true;
            }
        }
        return false;
    }

    /** The section at that corner, or -1 when the client does not have it. */
    private static int index(RenderChunk[] chunks, int x, int y, int z, int wide, int tall, int floor) {
        int row = y - floor >> 4;
        if (row < 0 || row >= tall) {
            return -1;
        }
        int i = (Mth.positiveModulo(z >> 4, wide) * tall + row) * wide + Mth.positiveModulo(x >> 4, wide);
        RenderChunk chunk = chunks[i];
        if (chunk == null) {
            return -1;
        }
        // The grid wraps around: past its edge is the far side of it.
        BlockPos origin = chunk.getOrigin();
        return origin.getX() == x && origin.getZ() == z ? i : -1;
    }

    /** One node per section, shared by every camera; good until the area is replaced. */
    private static final IdentityHashMap<RenderChunk, LevelRenderer.RenderChunkInfo> NODES = new IdentityHashMap<>();
    private static ViewArea nodesOwner;

    private static Constructor<LevelRenderer.RenderChunkInfo> constructor;
    private static boolean probed;

    /**
     * {@code RenderChunkInfo}'s constructor is package-private inside {@code LevelRenderer} and an
     * access transformer entry for a constructor does not apply reliably. Null (with a warning)
     * leaves captures with what the player can see.
     */
    private static Constructor<LevelRenderer.RenderChunkInfo> constructor() {
        if (!probed) {
            probed = true;
            try {
                var ctor = LevelRenderer.RenderChunkInfo.class.getDeclaredConstructor(
                        RenderChunk.class, Direction.class, int.class);
                ctor.setAccessible(true);
                constructor = ctor;
            } catch (ReflectiveOperationException | RuntimeException e) {
                LOGGER.warn("Could not reach RenderChunkInfo's constructor; captures keep the player's visibility", e);
            }
        }
        return constructor;
    }
}
