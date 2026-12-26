package dev.nano.ndidisplays.compat.concertstage;

import com.mojang.logging.LogUtils;
import dev.nano.ndidisplays.block.LedBumperBlock;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.fml.ModList;

import java.lang.reflect.Method;
import java.util.function.BiFunction;

/**
 * Bridge to the chain hoists of Concert Stage Craft ({@code com.concertstage.api.HoistHooks},
 * CSC 1.1.1+), by reflection: no compile dependency, and nothing happens without Concert Stage.
 *
 * <p>What it says to CSC about the {@link LedBumperBlock LED bumper}:
 * <ul>
 * <li>{@code registerTarget}: the hook bears on the bumper's shackle, lower than where a bare hook
 * hangs (and, for a wall bar, on the screen plane at the back of its cell). The chain is drawn down to it.</li>
 * <li>{@code registerLoad}: a hook hanging in the cell right behind a bumper (the screen plane is
 * on the edge between the two cells) carries that bumper.</li>
 * </ul>
 * Lifting itself needs no hook: CSC already takes blocks of the {@code ndi*} namespace and of
 * the {@code concertstage:hoist_load} tag, with the cabinets hanging under them.
 */
public final class CscHoists {

    private CscHoists() {
    }

    private static boolean tried;
    private static Method hookCell, registerTarget, registerLoad, hoistOver;

    private static synchronized boolean load() {
        if (tried) {
            return hookCell != null;
        }
        tried = true;
        if (!ModList.get().isLoaded("concertstage")) {
            return false;
        }
        try {
            Class<?> c = Class.forName("com.concertstage.api.HoistHooks");
            hookCell = c.getMethod("hookCell", BlockGetter.class, BlockPos.class);
            registerTarget = c.getMethod("registerTarget", BiFunction.class);
            try {
                hoistOver = c.getMethod("hoistOver", BlockGetter.class, BlockPos.class);
            } catch (NoSuchMethodException e) {
                hoistOver = null;
            }
            try {
                registerLoad = c.getMethod("registerLoad", BiFunction.class);
            } catch (NoSuchMethodException e) {
                registerLoad = null;   // early 1.1.1 API: the hook must be in the bumper's own cell
            }
            return true;
        } catch (ReflectiveOperationException | LinkageError e) {
            hookCell = null;
            LogUtils.getLogger().info("NDI Displays: Concert Stage without its hoist API (1.1.1+): "
                    + "bumpers are lifted, the hook is drawn where it hangs");
            return false;
        }
    }

    private static Object call(Method m, Object... args) {
        try {
            return m.invoke(null, args);
        } catch (ReflectiveOperationException | RuntimeException e) {
            return null;
        }
    }

    /** Registers the bumper callbacks with Concert Stage (common setup, once, both sides). */
    public static void init() {
        if (!load()) {
            return;
        }
        BiFunction<BlockGetter, BlockPos, Vec3> target = CscHoists::target;
        call(registerTarget, target);
        if (registerLoad != null) {
            BiFunction<BlockGetter, BlockPos, BlockPos> carried = CscHoists::load;
            call(registerLoad, carried);
        }
        LogUtils.getLogger().info("NDI Displays: LED bumpers hooked into Concert Stage hoists");
    }

    /** The bumper a hook in {@code cell} carries: the one in the cell, or one right in front of it. */
    public static BlockPos bumperAt(BlockGetter level, BlockPos cell) {
        BlockState s = level.getBlockState(cell);
        if (LedBumperBlock.isBumper(s)) {
            return s.getValue(LedBumperBlock.CLAMPED) ? null : cell;
        }
        if (!s.isAir()) {
            return null;
        }
        for (Direction d : Direction.Plane.HORIZONTAL) {
            BlockPos n = cell.relative(d);
            BlockState b = level.getBlockState(n);
            if (LedBumperBlock.isBumper(b) && !b.getValue(LedBumperBlock.CLAMPED)
                    && cell.equals(LedBumperBlock.cellBehind(b, n))) {
                return n;
            }
        }
        return null;
    }

    /** Does the hook of a Concert Stage hoist hold the bumper at {@code pos}? */
    public static boolean onHoist(BlockGetter level, BlockPos pos) {
        BlockState bar = level.getBlockState(pos);
        if (!load() || hoistOver == null || !LedBumperBlock.isBumper(bar) || bar.getValue(LedBumperBlock.CLAMPED)) {
            return false;
        }
        BlockPos behind = LedBumperBlock.cellBehind(bar, pos);
        return call(hoistOver, level, pos) != null
                || behind != null && pos.equals(bumperAt(level, behind)) && call(hoistOver, level, behind) != null;
    }

    /** HoistHooks.registerLoad: an empty hook cell right behind a bumper carries the bumper. */
    static BlockPos load(BlockGetter level, BlockPos cell) {
        if (!level.getBlockState(cell).isAir()) {
            return null;
        }
        return bumperAt(level, cell);
    }

    /** HoistHooks.registerTarget: the shackle of the bumper this hoist carries, or null. */
    static Vec3 target(BlockGetter level, BlockPos hoistMain) {
        Object c = call(hookCell, level, hoistMain);
        if (!(c instanceof BlockPos cell)) {
            return null;
        }
        BlockPos b = bumperAt(level, cell);
        return b == null ? null : LedBumperBlock.shackleCrown(level.getBlockState(b), b);
    }
}
