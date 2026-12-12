package dev.nano.ndidisplays.net;

import dev.nano.ndidisplays.relay.RelayServer;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.network.NetworkEvent;

import java.util.List;
import java.util.function.Supplier;

/**
 * Client to server: the NDI sources this client can see on its own LAN and is willing to
 * upload for players who cannot. Only sent when the player allows {@code relay.share}.
 */
public record RelayOfferPacket(List<String> names) {

    public static void encode(RelayOfferPacket msg, FriendlyByteBuf buf) {
        RelayCatalogPacket.writeNames(buf, msg.names, RelayCatalogPacket.MAX_NAMES);
    }

    public static RelayOfferPacket decode(FriendlyByteBuf buf) {
        return new RelayOfferPacket(RelayCatalogPacket.readNames(buf, RelayCatalogPacket.MAX_NAMES));
    }

    public static void handle(RelayOfferPacket msg, Supplier<NetworkEvent.Context> ctx) {
        var player = ctx.get().getSender();
        if (player != null) {
            ctx.get().enqueueWork(() -> RelayServer.onOffer(player, msg.names));
        }
        ctx.get().setPacketHandled(true);
    }
}
