package dev.nano.ndidisplays.compat.littletiles;

import com.mojang.logging.LogUtils;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.Mth;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraftforge.fml.ModList;
import team.creative.creativecore.common.util.math.base.Facing;
import team.creative.creativecore.common.util.math.geo.VectorFan;
import team.creative.creativecore.common.util.math.vec.Vec3f;
import team.creative.creativecore.common.util.type.list.Pair;
import team.creative.littletiles.common.block.entity.BETiles;
import team.creative.littletiles.common.block.little.tile.LittleTile;
import team.creative.littletiles.common.block.mc.BlockTile;
import team.creative.littletiles.common.math.box.LittleBox;
import team.creative.littletiles.common.math.box.LittleTransformableBox;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;

/**
 * The real surfaces of LittleTiles blocks, for the projector's light to land on: boxes as they were
 * carved, slopes included. Glass tiles are left out, as glass blocks are.
 *
 * <p>One of these serves one look at the world. The surfaces outlive it: they are only worked out
 * again when the block or one beside it was carved. Client render thread only.
 */
public final class LittleTilesSurfaces {

    private static boolean usable = ModList.get().isLoaded("littletiles");
    /** By block entity, so that they go with it. */
    private static final Map<Object, Faces> KNOWN = new WeakHashMap<>();

    private record Faces(long of, List<float[]> quads) {
    }

    private record Tiles(Object entity, int grid, List<int[]> boxes, List<LittleTransformableBox> slopes, long hash) {
    }

    private final Level level;
    private final Map<BlockPos, Tiles> read = new HashMap<>();

    private LittleTilesSurfaces(Level level) {
        this.level = level;
    }

    /** Null without LittleTiles. */
    public static LittleTilesSurfaces in(Level level) {
        return usable ? new LittleTilesSurfaces(level) : null;
    }

    public boolean isTiles(BlockState state) {
        try {
            return usable && (Object) state.getBlock() instanceof BlockTile;
        } catch (LinkageError e) {
            return giveUp(e);
        }
    }

    /** Quads relative to the block's corner: four corners of xyz, then the normal. */
    public List<float[]> faces(BlockPos pos) {
        if (!usable) {
            return List.of();
        }
        try {
            Tiles tiles = read(pos);
            return tiles == null ? List.of() : faces(pos, tiles);
        } catch (LinkageError | RuntimeException e) {
            giveUp(e);
            return List.of();
        }
    }

    private static boolean giveUp(Throwable e) {
        usable = false;
        LogUtils.getLogger().warn("[ndidisplays] this LittleTiles version cannot be read;"
                + " projectors skip its blocks", e);
        return false;
    }

    private Tiles read(BlockPos pos) {
        if (read.containsKey(pos)) {
            return read.get(pos);
        }
        Tiles tiles = null;
        Object entity = level.getBlockEntity(pos);
        if (entity instanceof BETiles be && be.hasLoaded()) {
            List<int[]> boxes = new ArrayList<>();
            List<LittleTransformableBox> slopes = new ArrayList<>();
            int grid = be.getGrid().count;
            long hash = grid;
            for (Pair<?, LittleTile> pair : be.allTiles()) {
                if (pair.value.isTranslucent()) {
                    continue;
                }
                for (LittleBox box : pair.value) {
                    int[] shape = box.getArray();
                    hash = hash * 1_000_003L + Arrays.hashCode(shape);
                    if (box instanceof LittleTransformableBox slope) {
                        slopes.add(slope);
                    } else {
                        boxes.add(shape);
                    }
                }
            }
            tiles = new Tiles(entity, grid, boxes, slopes, hash);
        }
        read.put(pos.immutable(), tiles);
        return tiles;
    }

    private List<float[]> faces(BlockPos pos, Tiles tiles) {
        long of = tiles.hash;
        Tiles[] beside = new Tiles[6];
        boolean[] walled = new boolean[6];
        for (Direction side : Direction.values()) {
            int i = side.ordinal();
            BlockPos at = pos.relative(side);
            BlockState state = level.getBlockState(at);
            if (isTiles(state)) {
                beside[i] = read(at);
            } else {
                walled[i] = state.isSolidRender(level, at);
            }
            of = of * 1_000_003L + (beside[i] != null ? beside[i].hash : walled[i] ? 1L : 0L);
        }
        Faces known = KNOWN.get(tiles.entity);
        if (known != null && known.of == of) {
            return known.quads;
        }

        List<float[]> own = new ArrayList<>(tiles.boxes.size());
        for (int[] box : tiles.boxes) {
            own.add(scaled(box, tiles.grid));
        }
        List<float[]> around = new ArrayList<>();
        for (Direction side : Direction.values()) {
            int i = side.ordinal();
            if (walled[i]) {
                against(around, side, new float[]{0, 0, 0, 1, 1, 1});
            } else if (beside[i] != null) {
                for (int[] box : beside[i].boxes) {
                    against(around, side, scaled(box, beside[i].grid));
                }
            }
        }
        List<float[]> quads = TileFaces.of(own, around);
        // The ends of slopes that stand side by side touch, and are not outside either.
        List<float[]> boxes = new ArrayList<>(own);
        boxes.addAll(around);
        Map<List<Integer>, Integer> ends = new HashMap<>();
        if (!tiles.slopes.isEmpty()) {
            ends(ends, tiles, null);
            for (Direction side : Direction.values()) {
                if (beside[side.ordinal()] != null) {
                    ends(ends, beside[side.ordinal()], side);
                }
            }
        }
        for (LittleTransformableBox slope : tiles.slopes) {
            LittleTransformableBox.VectorFanCache shape = slope.requestCache();
            for (Facing facing : Facing.values()) {
                LittleTransformableBox.VectorFanFaceCache face = shape.get(facing);
                fan(quads, face.tiltedStrip1, tiles.grid);
                fan(quads, face.tiltedStrip2, tiles.grid);
                for (VectorFan strip : face.axisStrips) {
                    if (ends.getOrDefault(outline(strip, tiles.grid, null), 0) < 2
                            && !covered(strip, tiles.grid, facing, boxes)) {
                        fan(quads, strip, tiles.grid);
                    }
                }
            }
        }
        KNOWN.put(tiles.entity, new Faces(of, quads));
        return quads;
    }

    private static float[] scaled(int[] box, int grid) {
        float[] out = new float[6];
        for (int i = 0; i < 6; i++) {
            out[i] = box[i] / (float) grid;
        }
        return out;
    }

    /** Moves a neighbour's box to where it is seen from here, if it touches this block at all. */
    private static void against(List<float[]> around, Direction side, float[] box) {
        int axis = side.getAxis().ordinal();
        boolean positive = side.getAxisDirection() == Direction.AxisDirection.POSITIVE;
        if (positive ? box[axis] > 0.0F : box[axis + 3] < 1.0F) {
            return;
        }
        box[axis] = positive ? 1.0F : -1.0F;
        box[axis + 3] = positive ? 2.0F : 0.0F;
        around.add(box);
    }

    /** Counts the flat ends of a block's slopes by where they are; {@code side} is where the block is. */
    private static void ends(Map<List<Integer>, Integer> count, Tiles tiles, Direction side) {
        for (LittleTransformableBox slope : tiles.slopes) {
            LittleTransformableBox.VectorFanCache shape = slope.requestCache();
            for (Facing facing : Facing.values()) {
                for (VectorFan strip : shape.get(facing).axisStrips) {
                    count.merge(outline(strip, tiles.grid, side), 1, Integer::sum);
                }
            }
        }
    }

    /** The same for two polygons with the same corners, whichever way round they go. */
    private static List<Integer> outline(VectorFan fan, int grid, Direction side) {
        List<Integer> corners = new ArrayList<>(fan.count());
        for (int i = 0; i < fan.count(); i++) {
            Vec3f c = fan.get(i);
            int hash = 0;
            float[] at = {c.x / grid, c.y / grid, c.z / grid};
            for (int axis = 0; axis < 3; axis++) {
                float moved = side == null ? at[axis]
                        : at[axis] + (axis == 0 ? side.getStepX() : axis == 1 ? side.getStepY() : side.getStepZ());
                hash = hash * 40009 + Math.round(moved * 4096.0F);
            }
            corners.add(hash);
        }
        corners.sort(null);
        return corners;
    }

    /** Whether one box lies against all of a slope's flat end. */
    private static boolean covered(VectorFan fan, int grid, Facing facing, List<float[]> boxes) {
        int axis = switch (facing) {
            case WEST, EAST -> 0;
            case DOWN, UP -> 1;
            case NORTH, SOUTH -> 2;
        };
        boolean positive = facing == Facing.EAST || facing == Facing.UP || facing == Facing.SOUTH;
        next:
        for (float[] box : boxes) {
            for (int i = 0; i < fan.count(); i++) {
                Vec3f c = fan.get(i);
                float[] at = {c.x / grid, c.y / grid, c.z / grid};
                for (int a = 0; a < 3; a++) {
                    if (a == axis ? Math.abs(at[a] - box[positive ? a : a + 3]) > 1.0E-4F
                            : at[a] < box[a] - 1.0E-4F || at[a] > box[a + 3] + 1.0E-4F) {
                        continue next;
                    }
                }
            }
            return true;
        }
        return false;
    }

    private static void fan(List<float[]> quads, VectorFan fan, int grid) {
        if (fan == null || fan.count() < 3) {
            return;
        }
        int n = fan.count();
        float nx = 0;
        float ny = 0;
        float nz = 0;
        for (int i = 0; i < n; i++) {
            Vec3f a = fan.get(i);
            Vec3f b = fan.get((i + 1) % n);
            nx += (a.y - b.y) * (a.z + b.z);
            ny += (a.z - b.z) * (a.x + b.x);
            nz += (a.x - b.x) * (a.y + b.y);
        }
        float length = Mth.sqrt(nx * nx + ny * ny + nz * nz);
        if (length < 1.0E-6F) {
            return;
        }
        for (int i = 1; i < n - 1; i += 2) {
            float[] q = new float[15];
            Vec3f[] corners = {fan.get(0), fan.get(i), fan.get(i + 1), fan.get(Math.min(i + 2, n - 1))};
            for (int c = 0; c < 4; c++) {
                q[c * 3] = corners[c].x / grid;
                q[c * 3 + 1] = corners[c].y / grid;
                q[c * 3 + 2] = corners[c].z / grid;
            }
            q[12] = nx / length;
            q[13] = ny / length;
            q[14] = nz / length;
            quads.add(q);
        }
    }
}
