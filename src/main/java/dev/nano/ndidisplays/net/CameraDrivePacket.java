package dev.nano.ndidisplays.net;

import dev.nano.ndidisplays.block.NdiCameraBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/**
 * An operator driving a jib or a dolly, or handing it back to its automatic movement. Sent when a
 * key goes down or up, and again every half second while one is held.
 */
public record CameraDrivePacket(BlockPos pos, boolean manual, double a, double b, float speedA, float speedB) {

    public static void encode(CameraDrivePacket m, FriendlyByteBuf b) {
        b.writeBlockPos(m.pos);
        b.writeBoolean(m.manual);
        b.writeDouble(m.a);
        b.writeDouble(m.b);
        b.writeFloat(m.speedA);
        b.writeFloat(m.speedB);
    }

    public static CameraDrivePacket decode(FriendlyByteBuf b) {
        return new CameraDrivePacket(b.readBlockPos(), b.readBoolean(), b.readDouble(), b.readDouble(),
                b.readFloat(), b.readFloat());
    }

    public static void handle(CameraDrivePacket m, Supplier<NetworkEvent.Context> context) {
        context.get().enqueueWork(() -> {
            var player = context.get().getSender();
            if (player == null || !Double.isFinite(m.a) || !Double.isFinite(m.b)
                    || !Float.isFinite(m.speedA) || !Float.isFinite(m.speedB)
                    || !NetworkHandler.mayOperateCamera(player, m.pos)) {
                return;
            }
            var level = player.serverLevel();
            if (level.getBlockEntity(m.pos) instanceof NdiCameraBlockEntity camera && camera.canDrive()) {
                camera.drive(m.manual, m.a, m.b, m.speedA, m.speedB);
                level.sendBlockUpdated(m.pos, camera.getBlockState(), camera.getBlockState(), 2);
            }
        });
        context.get().setPacketHandled(true);
    }
}
