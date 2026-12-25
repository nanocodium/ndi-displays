package dev.nano.ndidisplays.computer;

import dev.nano.ndidisplays.NdiDisplays;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.saveddata.SavedData;

import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * What is on the screen and the drive of every computer in a level.
 *
 * Each player's game draws a computer's desktop for itself, and only one of them sends it over NDI. The
 * server keeps the desktop, so they all draw the same one, also after a restart or for who joins later.
 * It never looks inside: a desktop is a few named parts, each packed by the client that changed it.
 */
public class SharedDesktops extends SavedData {

    private static final String NAME = "ndidisplays_computers";

    /** One part, packed. */
    public static final int MAX_PART = 512 * 1024;
    private static final int MAX_MACHINE = 1024 * 1024;
    private static final int MAX_LEVEL = 64 * 1024 * 1024;
    private static final int MAX_PARTS = 24;
    public static final int MAX_KEY = 32;

    /** @param at when it arrived, on this server's clock */
    public record Part(byte[] data, long at) {
    }

    private final Map<BlockPos, Map<String, Part>> machines = new HashMap<>();
    private long total;

    public static SharedDesktops get(ServerLevel level) {
        return level.getDataStorage().computeIfAbsent(SharedDesktops::load, SharedDesktops::new, NAME);
    }

    public Map<String, Part> parts(BlockPos pos) {
        return machines.getOrDefault(pos, Map.of());
    }

    /** Keeps a part, or drops it when there is nothing in it. False when it does not fit. */
    public boolean put(BlockPos pos, String key, byte[] data) {
        Map<String, Part> parts = machines.computeIfAbsent(pos.immutable(), p -> new LinkedHashMap<>());
        Part old = parts.get(key);
        int before = old == null ? 0 : old.data.length;
        if (data.length > 0) {
            long machine = parts.values().stream().mapToLong(p -> p.data.length).sum() - before + data.length;
            if (data.length > MAX_PART || machine > MAX_MACHINE || total - before + data.length > MAX_LEVEL
                    || old == null && parts.size() >= MAX_PARTS) {
                return false;
            }
            parts.put(key, new Part(data, System.currentTimeMillis()));
        } else {
            parts.remove(key);
        }
        total += data.length - before;
        setDirty();
        return true;
    }

    public void forget(BlockPos pos) {
        Map<String, Part> gone = machines.remove(pos);
        if (gone != null) {
            total -= gone.values().stream().mapToLong(p -> p.data.length).sum();
            setDirty();
        }
    }

    private static SharedDesktops load(CompoundTag tag) {
        SharedDesktops all = new SharedDesktops();
        for (Tag t : tag.getList("Machines", Tag.TAG_COMPOUND)) {
            CompoundTag machine = (CompoundTag) t;
            Map<String, Part> parts = new LinkedHashMap<>();
            for (Tag p : machine.getList("Parts", Tag.TAG_COMPOUND)) {
                CompoundTag part = (CompoundTag) p;
                byte[] data = part.getByteArray("Data");
                parts.put(part.getString("Key"), new Part(data, part.getLong("At")));
                all.total += data.length;
            }
            all.machines.put(BlockPos.of(machine.getLong("Pos")), parts);
        }
        return all;
    }

    @Override
    public CompoundTag save(CompoundTag tag) {
        ListTag list = new ListTag();
        machines.forEach((pos, parts) -> {
            ListTag packed = new ListTag();
            parts.forEach((key, part) -> {
                CompoundTag one = new CompoundTag();
                one.putString("Key", key);
                one.putLong("At", part.at);
                one.putByteArray("Data", part.data);
                packed.add(one);
            });
            if (!packed.isEmpty()) {
                CompoundTag machine = new CompoundTag();
                machine.putLong("Pos", pos.asLong());
                machine.put("Parts", packed);
                list.add(machine);
            }
        });
        tag.put("Machines", list);
        return tag;
    }

    static boolean isComputer(ServerLevel level, BlockPos pos) {
        return level.isLoaded(pos) && level.getBlockState(pos).is(NdiDisplays.COMPUTER.get());
    }
}
