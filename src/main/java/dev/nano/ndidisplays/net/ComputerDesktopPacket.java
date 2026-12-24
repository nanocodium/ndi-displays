package dev.nano.ndidisplays.net;

import dev.nano.ndidisplays.computer.DesktopServer;
import dev.nano.ndidisplays.computer.SharedDesktops;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/**
 * A part of a computer's desktop. To the server it goes in pieces, as a player's packets are small; back
 * it comes whole. Without a key it asks for the whole desktop, or says that this was all of it.
 *
 * @param age how long ago the part was made, in milliseconds
 */
public record ComputerDesktopPacket(BlockPos pos, String key, int index, int count, long age, byte[] data) {

    public static final int PIECE = 30_000;

    public static void encode(ComputerDesktopPacket msg, FriendlyByteBuf buf) {
        buf.writeBlockPos(msg.pos);
        buf.writeUtf(msg.key, SharedDesktops.MAX_KEY);
        buf.writeVarInt(msg.index);
        buf.writeVarInt(msg.count);
        buf.writeVarLong(msg.age);
        buf.writeByteArray(msg.data);
    }

    public static ComputerDesktopPacket decode(FriendlyByteBuf buf) {
        return new ComputerDesktopPacket(buf.readBlockPos(), buf.readUtf(SharedDesktops.MAX_KEY), buf.readVarInt(),
                buf.readVarInt(), buf.readVarLong(), buf.readByteArray(SharedDesktops.MAX_PART));
    }

    public static void handle(ComputerDesktopPacket msg, Supplier<NetworkEvent.Context> ctx) {
        NetworkEvent.Context context = ctx.get();
        context.enqueueWork(() -> {
            if (context.getDirection().getReceptionSide().isServer()) {
                if (context.getSender() != null) {
                    DesktopServer.receive(context.getSender(), msg);
                }
            } else {
                DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () ->
                        dev.nano.ndidisplays.client.computer.Computers.receive(msg));
            }
        });
        context.setPacketHandled(true);
    }
}
