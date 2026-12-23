package dev.nano.ndidisplays.net;

import dev.nano.ndidisplays.block.ProjectionScreenBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/** A key pressed for one projection screen: up, stop or down. {@code motor} is a {@link ProjectionScreenBlockEntity.Motor}. */
public record ScreenMotorPacket(BlockPos pos, int motor) {

    public static void encode(ScreenMotorPacket m, FriendlyByteBuf b) {
        b.writeBlockPos(m.pos);
        b.writeByte(m.motor);
    }

    public static ScreenMotorPacket decode(FriendlyByteBuf b) {
        return new ScreenMotorPacket(b.readBlockPos(), b.readByte());
    }

    public static void handle(ScreenMotorPacket m, Supplier<NetworkEvent.Context> context) {
        context.get().enqueueWork(() -> {
            var player = context.get().getSender();
            if (player != null && NetworkHandler.mayOperateRemote(player, m.pos)
                    && player.level().getBlockEntity(m.pos) instanceof ProjectionScreenBlockEntity screen) {
                screen.run(ProjectionScreenBlockEntity.Motor.byId(m.motor));
            }
        });
        context.get().setPacketHandled(true);
    }
}
