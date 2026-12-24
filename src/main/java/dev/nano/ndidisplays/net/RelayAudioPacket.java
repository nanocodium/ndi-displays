package dev.nano.ndidisplays.net;

import dev.nano.ndidisplays.relay.RelayAudio;
import dev.nano.ndidisplays.relay.RelayServer;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/**
 * A moment of a relayed source's sound, from the feeding client to the server or from the server to a
 * player who can hear it. Like the pictures it is handled on the network thread.
 */
public record RelayAudioPacket(String name, int rate, byte[] data) {

    public static void encode(RelayAudioPacket msg, FriendlyByteBuf buf) {
        buf.writeUtf(RelayCatalogPacket.clip(msg.name), RelayCatalogPacket.MAX_NAME);
        buf.writeVarInt(msg.rate);
        buf.writeByteArray(msg.data);
    }

    public static RelayAudioPacket decode(FriendlyByteBuf buf) {
        return new RelayAudioPacket(buf.readUtf(RelayCatalogPacket.MAX_NAME), buf.readVarInt(),
                buf.readByteArray(RelayAudio.MAX_BYTES));
    }

    public boolean valid() {
        return data.length > 0 && rate >= RelayAudio.MIN_RATE && rate <= RelayAudio.MAX_RATE;
    }

    public static void handle(RelayAudioPacket msg, Supplier<NetworkEvent.Context> ctx) {
        NetworkEvent.Context context = ctx.get();
        if (msg.valid()) {
            if (context.getDirection().getReceptionSide().isServer()) {
                var player = context.getSender();
                if (player != null) {
                    RelayServer.onUploadAudio(player, msg);
                }
            } else {
                DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () ->
                        dev.nano.ndidisplays.client.relay.RelayClient.onAudio(msg));
            }
        }
        context.setPacketHandled(true);
    }
}
