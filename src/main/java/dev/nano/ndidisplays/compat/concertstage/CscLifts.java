package dev.nano.ndidisplays.compat.concertstage;

import com.mojang.logging.LogUtils;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraftforge.fml.ModList;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;

/**
 * Reads the blocks a travelling Concert Stage rig carries, by reflection: no compile dependency.
 *
 * <p>While a lift or hoist moves, the truss and everything hanging on it leave the world and live
 * in a {@code LiftStructureEntity}, which draws each one through its own renderer.
 */
public final class CscLifts {

    /** A block on a travelling rig; {@code rel} is relative to the entity's position. */
    public record Carried(BlockPos rel, BlockState state, CompoundTag tag) {
    }

    private static boolean tried;
    private static Class<?> entityClass;
    private static Method entries;
    private static Method revision;
    private static Field rel;
    private static Field state;
    private static Field tag;

    private CscLifts() {
    }

    /** True when Concert Stage is installed and its lifts can be read. */
    public static synchronized boolean available() {
        if (!tried) {
            tried = true;
            if (ModList.get().isLoaded("concertstage")) {
                try {
                    Class<?> type = Class.forName("com.concertstage.lift.LiftStructureEntity");
                    Class<?> entry = Class.forName("com.concertstage.lift.LiftStructureEntity$Entry");
                    entries = type.getMethod("entries");
                    revision = type.getMethod("revision");
                    rel = entry.getField("rel");
                    state = entry.getField("state");
                    tag = entry.getField("renderNbt");
                    entityClass = type;
                } catch (ReflectiveOperationException | LinkageError e) {
                    LogUtils.getLogger().info("[ndidisplays] this Concert Stage version moves its rigs"
                            + " differently; projectors on a moving truss are drawn by it alone ({})", e.toString());
                }
            }
        }
        return entityClass != null;
    }

    public static boolean isLift(Entity entity) {
        return available() && entityClass.isInstance(entity);
    }

    /** Changes whenever the blocks the rig carries change. */
    public static int revision(Entity lift) {
        try {
            return (int) revision.invoke(lift);
        } catch (ReflectiveOperationException | RuntimeException e) {
            return -1;
        }
    }

    /** The carried blocks of one kind that came with client data. Empty until the rig's blocks arrive. */
    public static List<Carried> carried(Entity lift, net.minecraft.world.level.block.Block block) {
        List<Carried> out = new ArrayList<>();
        try {
            for (Object entry : (List<?>) entries.invoke(lift)) {
                if (state.get(entry) instanceof BlockState s && s.is(block)
                        && tag.get(entry) instanceof CompoundTag data) {
                    out.add(new Carried((BlockPos) rel.get(entry), s, data));
                }
            }
        } catch (ReflectiveOperationException | RuntimeException e) {
            LogUtils.getLogger().debug("[ndidisplays] could not read a moving rig", e);
        }
        return out;
    }
}
