package dev.nano.ndidisplays.net;

import dev.nano.ndidisplays.block.ProjectionScreenBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/** Size, lower limit and speed of a projection screen. Clamped in {@link ProjectionScreenBlockEntity#configure}. */
public record ScreenSetupPacket(BlockPos pos, float width, float aspect, float drop, float speed) {

    public static void encode(ScreenSetupPacket m, FriendlyByteBuf b) {
        b.writeBlockPos(m.pos);
        b.writeFloat(m.width);
        b.writeFloat(m.aspect);
        b.writeFloat(m.drop);
        b.writeFloat(m.speed);
    }

    public static ScreenSetupPacket decode(FriendlyByteBuf b) {
        return new ScreenSetupPacket(b.readBlockPos(), b.readFloat(), b.readFloat(), b.readFloat(), b.readFloat());
    }

    public static void handle(ScreenSetupPacket m, Supplier<NetworkEvent.Context> context) {
        context.get().enqueueWork(() -> {
            var player = context.get().getSender();
            if (player != null && NetworkHandler.mayConfigure(player, m.pos)
                    && player.level().getBlockEntity(m.pos) instanceof ProjectionScreenBlockEntity screen) {
                screen.configure(m.width, m.aspect, m.drop, m.speed);
            }
        });
        context.get().setPacketHandled(true);
    }
}
