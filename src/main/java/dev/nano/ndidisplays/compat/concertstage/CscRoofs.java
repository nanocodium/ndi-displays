package dev.nano.ndidisplays.compat.concertstage;

import com.mojang.logging.LogUtils;
import dev.nano.ndidisplays.block.ArchShape;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.fml.ModList;

import javax.annotation.Nullable;
import java.lang.reflect.Method;

/** Reads the arched roofs of Concert Stage by reflection, so a screen can be bent to one: no compile dependency. */
public final class CscRoofs {

    /** The arch of a roof's front or back, and where it is from the block that asked. */
    public record Fit(float span, float rise, float height, float side, float up, float out, Direction facing) {
    }

    /** Roof shapes that are an arc: standing free, and on posts along a truss. */
    private static final int ARC = 0;
    private static final int BOW = 3;
    /** Half the depth of a roof truss, from the middle to the outside of its tubes. */
    private static final double REACH = 7.75 / 16;
    /** The end trusses of a heavy roof are this much bigger. */
    private static final double HEAVY = 1.5;
    /** From the truss to the back of the screen: clears the roof sheet, which hangs 0.03 off it. */
    private static final double GAP = 0.05;
    /** How far from the arch the mount may be. */
    private static final double MAX_DISTANCE = 8;
    /** An arch seen from the other side counts as this much further away. */
    private static final double WRONG_SIDE = 4;
    /** The longest roof (96) starts at most this many chunks from its other end. */
    private static final int CHUNKS = 7;

    private static boolean tried;
    private static Class<?> roofClass;
    private static Method span;
    private static Method rise;
    private static Method shape;
    private static Method turn;
    private static Method cover;
    private static Method full;
    private static Method heavy;
    private static Method overhang;

    private CscRoofs() {
    }

    public static synchronized boolean available() {
        if (!tried) {
            tried = true;
            if (ModList.get().isLoaded("concertstage")) {
                try {
                    Class<?> type = Class.forName("com.concertstage.block.roof.RoofTrussBlockEntity");
                    span = type.getMethod("span");
                    rise = type.getMethod("rise");
                    shape = type.getMethod("shape");
                    turn = type.getMethod("turn");
                    cover = type.getMethod("cover");
                    full = type.getMethod("isFull");
                    heavy = type.getMethod("isHeavy");
                    overhang = type.getMethod("overhang");
                    roofClass = type;
                } catch (ReflectiveOperationException | LinkageError e) {
                    LogUtils.getLogger().info("[ndidisplays] this Concert Stage version builds its roofs"
                            + " differently; arched screens have to be set by hand ({})", e.toString());
                }
            }
        }
        return roofClass != null;
    }

    /** The nearest arched roof end to {@code mount}, one that looks towards {@code facing} if there is a choice. */
    @Nullable
    public static Fit nearest(Level level, BlockPos mount, Direction facing) {
        if (!available()) {
            return null;
        }
        Fit best = null;
        double least = Double.MAX_VALUE;
        int cx = mount.getX() >> 4;
        int cz = mount.getZ() >> 4;
        for (int x = cx - CHUNKS; x <= cx + CHUNKS; x++) {
            for (int z = cz - CHUNKS; z <= cz + CHUNKS; z++) {
                LevelChunk chunk = level.getChunkSource().getChunkNow(x, z);
                if (chunk == null) {
                    continue;
                }
                for (BlockEntity be : chunk.getBlockEntities().values()) {
                    if (!roofClass.isInstance(be)) {
                        continue;
                    }
                    for (int end = 0; end < 2; end++) {
                        Fit fit = end(be, mount, end == 1);
                        if (fit == null) {
                            continue;
                        }
                        double distance = distance(fit);
                        if (distance > MAX_DISTANCE) {
                            continue;
                        }
                        distance += fit.facing == facing ? 0 : WRONG_SIDE;
                        if (distance < least) {
                            least = distance;
                            best = fit;
                        }
                    }
                }
            }
        }
        return best;
    }

    /** One end of a roof: the frame its foot carries, or the one at the far end of its sheet. */
    @Nullable
    private static Fit end(BlockEntity roof, BlockPos mount, boolean far) {
        try {
            int kind = (int) shape.invoke(roof);
            double up = (double) rise.invoke(roof);
            if (kind != ARC && kind != BOW || up <= 0) {
                return null;
            }
            int length = (int) span.invoke(roof);
            int wide = (int) cover.invoke(roof);
            boolean whole = (boolean) full.invoke(roof);
            Direction along = Direction.from2DDataValue((int) turn.invoke(roof));
            // the sheet goes to the right of the frame's direction, or to the left when negative
            Direction sheet = wide < 0 ? along.getCounterClockWise() : along.getClockWise();
            Direction facing = far ? sheet : sheet.getOpposite();

            double reach = (boolean) heavy.invoke(roof) ? REACH * HEAVY : REACH;
            double outside = reach + GAP + (whole ? (int) overhang.invoke(roof) : 0);
            Vec3 middle = Vec3.atLowerCornerOf(roof.getBlockPos()).add(0.5, REACH, 0.5)
                    .add(Vec3.atLowerCornerOf(along.getNormal()).scale(length / 2.0))
                    .add(Vec3.atLowerCornerOf(sheet.getNormal()).scale(far ? Math.abs(wide) : 0))
                    .add(Vec3.atLowerCornerOf(facing.getNormal()).scale(outside))
                    .subtract(Vec3.atCenterOf(mount));
            return new Fit(length, (float) up, (float) (reach * 2),
                    (float) middle.dot(Vec3.atLowerCornerOf(facing.getCounterClockWise().getNormal())),
                    (float) middle.y,
                    (float) middle.dot(Vec3.atLowerCornerOf(facing.getNormal())), facing);
        } catch (ReflectiveOperationException | RuntimeException e) {
            LogUtils.getLogger().debug("[ndidisplays] could not read a roof", e);
            return null;
        }
    }

    /** From the mount to the nearest point of the arch. */
    private static double distance(Fit fit) {
        ArchShape arch = new ArchShape(fit.span, fit.rise, fit.height, false);
        int steps = Math.max(8, Math.round(fit.span));
        double least = Double.MAX_VALUE;
        for (int i = 0; i <= steps; i++) {
            ArchShape.Cut cut = arch.cut(i / (double) steps);
            double x = fit.side + (cut.topX() + cut.bottomX()) / 2;
            double y = fit.up + (cut.topY() + cut.bottomY()) / 2;
            least = Math.min(least, x * x + y * y + fit.out * fit.out);
        }
        return Math.sqrt(least);
    }
}
