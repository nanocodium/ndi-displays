package dev.nano.ndidisplays.net;

import dev.nano.ndidisplays.entity.DroneEntity;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.NetworkEvent;

import java.util.UUID;
import java.util.function.Supplier;

/** C2S: one tick of FPV stick + look + flight mode + brake while the sender is riding that drone. */
public record DroneInputPacket(UUID droneId, float forward, float strafe, float vertical,
                               float yaw, float pitch, byte flightMode, boolean brake) {

    public DroneInputPacket(UUID droneId, float forward, float strafe, float vertical,
                            float yaw, float pitch) {
        this(droneId, forward, strafe, vertical, yaw, pitch, (byte) 1, false);
    }

    public static void encode(DroneInputPacket msg, FriendlyByteBuf buf) {
        buf.writeUUID(msg.droneId);
        buf.writeFloat(finiteOrZero(msg.forward));
        buf.writeFloat(finiteOrZero(msg.strafe));
        buf.writeFloat(finiteOrZero(msg.vertical));
        buf.writeFloat(finiteOrZero(msg.yaw));
        buf.writeFloat(finiteOrZero(msg.pitch));
        buf.writeByte(msg.flightMode);
        buf.writeBoolean(msg.brake);
    }

    public static DroneInputPacket decode(FriendlyByteBuf buf) {
        return new DroneInputPacket(buf.readUUID(),
                finiteOrZero(buf.readFloat()),
                finiteOrZero(buf.readFloat()),
                finiteOrZero(buf.readFloat()),
                finiteOrZero(buf.readFloat()),
                finiteOrZero(buf.readFloat()),
                buf.readByte(),
                buf.readBoolean());
    }

    private static float finiteOrZero(float v) {
        return Float.isFinite(v) ? v : 0.0F;
    }

    public static void handle(DroneInputPacket msg, Supplier<NetworkEvent.Context> ctx) {
        ctx.get().enqueueWork(() -> {
            ServerPlayer player = ctx.get().getSender();
            if (player == null) {
                return;
            }
            DroneEntity drone = DroneEntity.find(player.level(), msg.droneId);
            if (drone == null || !drone.isPilotedBy(player)) {
                return;
            }
            drone.applyPilotInput(msg.forward, msg.strafe, msg.vertical,
                    msg.yaw, msg.pitch, msg.flightMode, msg.brake);
        });
        ctx.get().setPacketHandled(true);
    }
}
