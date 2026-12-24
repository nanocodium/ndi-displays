package dev.nano.ndidisplays.net;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/**
 * Server to client: start or stop uploading one local NDI source for the relay, in the
 * format the server chose. Sent again while uploading when the server wants frames of another
 * size: {@code budget} is the bytes per frame that every viewer's link can take (0: no limit).
 * {@code audio}: whether anyone can hear it, so that its sound is wanted too.
 */
public record RelayUploadPacket(String name, boolean active, int maxWidth, int fps, float quality, int budget,
                                boolean audio) {

    public static void encode(RelayUploadPacket msg, FriendlyByteBuf buf) {
        buf.writeUtf(RelayCatalogPacket.clip(msg.name), RelayCatalogPacket.MAX_NAME);
        buf.writeBoolean(msg.active);
        buf.writeVarInt(msg.maxWidth);
        buf.writeVarInt(msg.fps);
        buf.writeFloat(msg.quality);
        buf.writeVarInt(Math.max(0, msg.budget));
        buf.writeBoolean(msg.audio);
    }

    public static RelayUploadPacket decode(FriendlyByteBuf buf) {
        return new RelayUploadPacket(buf.readUtf(RelayCatalogPacket.MAX_NAME), buf.readBoolean(),
                buf.readVarInt(), buf.readVarInt(), buf.readFloat(), buf.readVarInt(), buf.readBoolean());
    }

    public static void handle(RelayUploadPacket msg, Supplier<NetworkEvent.Context> ctx) {
        DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () ->
                dev.nano.ndidisplays.client.relay.RelayClient.onUploadRequest(
                        msg.name, msg.active, msg.maxWidth, msg.fps, msg.quality, msg.budget, msg.audio));
        ctx.get().setPacketHandled(true);
    }
}
