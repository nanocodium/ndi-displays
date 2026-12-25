package dev.nano.ndidisplays.computer;

import dev.nano.ndidisplays.NdiDisplays;
import dev.nano.ndidisplays.block.ComputerBlockEntity;
import dev.nano.ndidisplays.net.ComputerDesktopPacket;
import dev.nano.ndidisplays.net.NetworkHandler;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.ChunkPos;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.network.PacketDistributor;

import java.io.ByteArrayOutputStream;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/** Takes desktop changes from whoever sits at a computer and passes them to everyone who can see it. */
@Mod.EventBusSubscriber(modid = NdiDisplays.MODID)
public final class DesktopServer {

    /** Far above what a desktop in use sends, and what a flood is cut down to. */
    private static final double BYTES_PER_SECOND = 768 * 1024;
    private static final double BURST = 4 * 1024 * 1024;

    private static final double REACH = 32;

    private static final class Player {
        double allowed = BURST;
        long since = System.nanoTime();
        BlockPos pos;
        String key;
        int next;
        final ByteArrayOutputStream pieces = new ByteArrayOutputStream();

        boolean spend(int bytes) {
            long now = System.nanoTime();
            allowed = Math.min(BURST, allowed + (now - since) / 1e9 * BYTES_PER_SECOND);
            since = now;
            if (allowed < bytes) {
                return false;
            }
            allowed -= bytes;
            return true;
        }
    }

    private static final Map<UUID, Player> PLAYERS = new HashMap<>();

    private DesktopServer() {
    }

    @SubscribeEvent
    public static void onLeave(PlayerEvent.PlayerLoggedOutEvent event) {
        PLAYERS.remove(event.getEntity().getUUID());
    }

    /** On the server thread. */
    public static void receive(ServerPlayer from, ComputerDesktopPacket msg) {
        ServerLevel level = from.serverLevel();
        if (!SharedDesktops.isComputer(level, msg.pos())) {
            return;
        }
        Player player = PLAYERS.computeIfAbsent(from.getUUID(), id -> new Player());
        if (msg.key().isEmpty()) {
            answer(from, level, player, msg.pos());
            return;
        }
        if (msg.index() == 0) {
            player.pieces.reset();
            player.pos = msg.pos();
            player.key = msg.key();
            player.next = 0;
        }
        if (!msg.pos().equals(player.pos) || !msg.key().equals(player.key) || msg.index() != player.next
                || !player.spend(msg.data().length + 64)
                || player.pieces.size() + msg.data().length > SharedDesktops.MAX_PART) {
            player.pos = null;
            return;
        }
        player.next++;
        player.pieces.writeBytes(msg.data());
        if (msg.index() < msg.count() - 1) {
            return;
        }
        player.pos = null;
        byte[] data = player.pieces.toByteArray();
        player.pieces.reset();
        if (!mayOperate(from, level, msg.pos())) {
            answer(from, level, player, msg.pos()); // back to what everyone else sees
            return;
        }
        if (!SharedDesktops.get(level).put(msg.pos(), msg.key(), data)) {
            return;
        }
        ComputerDesktopPacket out = new ComputerDesktopPacket(msg.pos(), msg.key(), 0, 1, 0, data);
        for (ServerPlayer other : level.getChunkSource().chunkMap.getPlayers(new ChunkPos(msg.pos()), false)) {
            if (other != from && NetworkHandler.DESKTOPS.isRemotePresent(other.connection.connection)) {
                NetworkHandler.DESKTOPS.send(PacketDistributor.PLAYER.with(() -> other), out);
            }
        }
    }

    /** Whoever may sit down at it: that takes no right to build, unlike setting up the other blocks. */
    private static boolean mayOperate(ServerPlayer player, ServerLevel level, BlockPos pos) {
        return !player.isSpectator() && player.distanceToSqr(pos.getCenter()) <= REACH * REACH
                && level.mayInteract(player, pos)
                && level.getBlockEntity(pos) instanceof ComputerBlockEntity pc && pc.mayUse(player);
    }

    /** Someone's game just started drawing this computer. Unanswered it asks again a little later. */
    private static void answer(ServerPlayer to, ServerLevel level, Player player, BlockPos pos) {
        Map<String, SharedDesktops.Part> parts = SharedDesktops.get(level).parts(pos);
        int bytes = parts.values().stream().mapToInt(p -> p.data().length).sum();
        if (!level.getChunkSource().chunkMap.getPlayers(new ChunkPos(pos), false).contains(to)
                || !player.spend(bytes + 256)) {
            return;
        }
        long now = System.currentTimeMillis();
        parts.forEach((key, part) -> NetworkHandler.DESKTOPS.send(PacketDistributor.PLAYER.with(() -> to),
                new ComputerDesktopPacket(pos, key, 0, 1, Math.max(0, now - part.at()), part.data())));
        NetworkHandler.DESKTOPS.send(PacketDistributor.PLAYER.with(() -> to),
                new ComputerDesktopPacket(pos, "", 0, 1, 0, new byte[0]));
    }
}
