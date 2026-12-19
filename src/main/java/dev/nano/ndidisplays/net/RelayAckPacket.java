package dev.nano.ndidisplays.net;

import dev.nano.ndidisplays.relay.RelayServer;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/**
 * "Frame {@code frameId} of {@code name} arrived whole." A viewer sends it to the server for
 * every relayed frame it assembles; the server sends it to the uploading player for every frame
 * that reached it. The sender paces the next frames from these ({@code RelayPacer}), instead of
 * guessing from its own socket.
 *
 * Handled where it lands, without waiting for a game tick: it only touches concurrent state, and
 * a tick's delay would read as a slow link.
 */
public record RelayAckPacket(String name, int frameId) {

    public static void encode(RelayAckPacket msg, FriendlyByteBuf buf) {
        buf.writeUtf(RelayCatalogPacket.clip(msg.name), RelayCatalogPacket.MAX_NAME);
        buf.writeVarInt(msg.frameId);
    }

    public static RelayAckPacket decode(FriendlyByteBuf buf) {
        return new RelayAckPacket(buf.readUtf(RelayCatalogPacket.MAX_NAME), buf.readVarInt());
    }

    public static void handle(RelayAckPacket msg, Supplier<NetworkEvent.Context> ctx) {
        NetworkEvent.Context context = ctx.get();
        if (context.getDirection().getReceptionSide().isServer()) {
            var player = context.getSender();
            if (player != null) {
                RelayServer.onAck(player, msg.name, msg.frameId);
            }
        } else {
            DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () ->
                    dev.nano.ndidisplays.client.relay.RelayClient.onUploadAck(msg.name, msg.frameId));
        }
        context.setPacketHandled(true);
    }
}
