package dev.nano.ndidisplays.net;

import dev.nano.ndidisplays.NdiDisplays;
import dev.nano.ndidisplays.block.DmxScreen;
import it.unimi.dsi.fastutil.longs.LongArrayList;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.LogicalSide;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.network.PacketDistributor;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Sends what a lighting console changed on LED walls and floors, once per tick.
 *
 * A fade moves every panel of a wall on every frame, and each used to send its whole NBT: hundreds
 * of packets a tick that all said the same. Panels in the same state now share one packet.
 */
@Mod.EventBusSubscriber(modid = NdiDisplays.MODID, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class ScreenDmxSync {

    private static final int MAX_PER_PACKET = 4096;

    private static final Map<Level, Set<DmxScreen.Panel>> PENDING = new ConcurrentHashMap<>();

    private record State(int dimmer, String source, int testPattern) {
    }

    private ScreenDmxSync() {
    }

    public static void queue(DmxScreen.Panel panel) {
        Level level = panel.blockEntity().getLevel();
        if (level != null && !level.isClientSide) {
            PENDING.computeIfAbsent(level, l -> ConcurrentHashMap.newKeySet()).add(panel);
        }
    }

    @SubscribeEvent
    public static void onLevelTick(TickEvent.LevelTickEvent event) {
        if (event.phase != TickEvent.Phase.END || event.side != LogicalSide.SERVER
                || !(event.level instanceof ServerLevel level)) {
            return;
        }
        Set<DmxScreen.Panel> pending = PENDING.get(level);
        if (pending == null || pending.isEmpty()) {
            return;
        }
        Map<ServerPlayer, Map<State, LongArrayList>> perPlayer = new HashMap<>();
        Map<Long, List<ServerPlayer>> watchers = new HashMap<>();
        for (DmxScreen.Panel panel : new ArrayList<>(pending)) {
            pending.remove(panel);
            BlockEntity be = panel.blockEntity();
            if (be.isRemoved() || be.getLevel() != level) {
                continue;
            }
            be.setChanged();
            State state = new State(panel.dmx().getDimmer(), panel.getSourceName(), panel.getTestPattern());
            for (ServerPlayer player : watchers.computeIfAbsent(ChunkPos.asLong(be.getBlockPos()),
                    c -> level.getChunkSource().chunkMap.getPlayers(new ChunkPos(c), false))) {
                perPlayer.computeIfAbsent(player, p -> new HashMap<>())
                        .computeIfAbsent(state, s -> new LongArrayList()).add(be.getBlockPos().asLong());
            }
        }
        perPlayer.forEach((player, states) -> states.forEach((state, panels) -> {
            for (int from = 0; from < panels.size(); from += MAX_PER_PACKET) {
                long[] part = panels.subList(from, Math.min(panels.size(), from + MAX_PER_PACKET)).toLongArray();
                NetworkHandler.CHANNEL.send(PacketDistributor.PLAYER.with(() -> player),
                        new ScreenDmxPacket(state.dimmer(), state.source(), state.testPattern(), part));
            }
        }));
    }

    @SubscribeEvent
    public static void onLevelUnload(net.minecraftforge.event.level.LevelEvent.Unload event) {
        PENDING.remove(event.getLevel());
    }
}
