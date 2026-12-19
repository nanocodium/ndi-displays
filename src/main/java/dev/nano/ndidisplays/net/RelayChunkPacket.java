package dev.nano.ndidisplays.net;

import dev.nano.ndidisplays.relay.RelayServer;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/**
 * One slice of one relayed JPEG frame, in either direction: an uploading client to the server,
 * or the server to a viewer.
 *
 * Frames are sliced because vanilla caps a client-to-server custom payload at 32 KiB. Neither
 * handler queues onto the game thread itself, which would add up to a full tick of latency to
 * every frame; they only touch concurrent state. Each whole frame is acknowledged back to its
 * sender ({@link RelayAckPacket}), which paces the next ones by it.
 */
public record RelayChunkPacket(String name, int frameId, int index, int count, byte[] data) {

    /** Data per slice from a client: well inside the 32767-byte serverbound payload limit. */
    public static final int UPLOAD_CHUNK = 30_000;
    /** Data per slice from the server: clientbound payloads may be up to 1 MiB. */
    public static final int DOWNLOAD_CHUNK = 240_000;
    /** Ceiling on slices per frame, which bounds a frame at a few MB. */
    public static final int MAX_CHUNKS = 128;

    public static void encode(RelayChunkPacket msg, FriendlyByteBuf buf) {
        buf.writeUtf(RelayCatalogPacket.clip(msg.name), RelayCatalogPacket.MAX_NAME);
        buf.writeVarInt(msg.frameId);
        buf.writeVarInt(msg.index);
        buf.writeVarInt(msg.count);
        buf.writeByteArray(msg.data);
    }

    public static RelayChunkPacket decode(FriendlyByteBuf buf) {
        String name = buf.readUtf(RelayCatalogPacket.MAX_NAME);
        int frameId = buf.readVarInt();
        int index = buf.readVarInt();
        int count = buf.readVarInt();
        byte[] data = buf.readByteArray(DOWNLOAD_CHUNK);
        return new RelayChunkPacket(name, frameId, index, count, data);
    }

    public boolean valid() {
        return count > 0 && count <= MAX_CHUNKS && index >= 0 && index < count && data.length > 0;
    }

    public static void handle(RelayChunkPacket msg, Supplier<NetworkEvent.Context> ctx) {
        NetworkEvent.Context context = ctx.get();
        if (context.getDirection().getReceptionSide().isServer()) {
            var player = context.getSender();
            if (player != null && msg.valid() && msg.data.length <= UPLOAD_CHUNK) {
                RelayServer.onUploadChunk(player, msg);
            }
        } else if (msg.valid()) {
            DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () ->
                    dev.nano.ndidisplays.client.relay.RelayClient.onChunk(msg));
        }
        context.setPacketHandled(true);
    }
}
