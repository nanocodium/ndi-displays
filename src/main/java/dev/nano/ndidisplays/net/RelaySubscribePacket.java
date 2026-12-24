package dev.nano.ndidisplays.net;

import dev.nano.ndidisplays.relay.RelayServer;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.network.NetworkEvent;

import java.util.List;
import java.util.function.Supplier;

/**
 * Client to server: the relayed sources this client is drawing right now, and those of them
 * whose sound it can use. Re-sent every few
 * seconds as a keepalive; a subscription the server stops hearing about lapses.
 */
public record RelaySubscribePacket(List<String> names, List<String> heard) {

    public static final int MAX_SUBSCRIPTIONS = 64;

    public static void encode(RelaySubscribePacket msg, FriendlyByteBuf buf) {
        RelayCatalogPacket.writeNames(buf, msg.names, MAX_SUBSCRIPTIONS);
        RelayCatalogPacket.writeNames(buf, msg.heard, MAX_SUBSCRIPTIONS);
    }

    public static RelaySubscribePacket decode(FriendlyByteBuf buf) {
        return new RelaySubscribePacket(RelayCatalogPacket.readNames(buf, MAX_SUBSCRIPTIONS),
                RelayCatalogPacket.readNames(buf, MAX_SUBSCRIPTIONS));
    }

    public static void handle(RelaySubscribePacket msg, Supplier<NetworkEvent.Context> ctx) {
        var player = ctx.get().getSender();
        if (player != null) {
            ctx.get().enqueueWork(() -> RelayServer.onSubscribe(player, msg.names, msg.heard));
        }
        ctx.get().setPacketHandled(true);
    }
}
