package dev.nano.ndidisplays.net;

import dev.nano.ndidisplays.block.DmxScreen;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/** S2C: the DMX state shared by many panels of LED wall or floor. See {@link ScreenDmxSync}. */
public record ScreenDmxPacket(int dimmer, String source, int testPattern, long[] panels) {

    public static void encode(ScreenDmxPacket msg, FriendlyByteBuf buf) {
        buf.writeByte(msg.dimmer);
        buf.writeUtf(msg.source);
        buf.writeVarInt(msg.testPattern);
        buf.writeLongArray(msg.panels);
    }

    public static ScreenDmxPacket decode(FriendlyByteBuf buf) {
        return new ScreenDmxPacket(buf.readUnsignedByte(), buf.readUtf(), buf.readVarInt(), buf.readLongArray());
    }

    public static void handle(ScreenDmxPacket msg, Supplier<NetworkEvent.Context> ctx) {
        ctx.get().enqueueWork(() -> DistExecutor.unsafeRunWhenOn(Dist.CLIENT,
                () -> () -> applyClient(msg)));
        ctx.get().setPacketHandled(true);
    }

    private static void applyClient(ScreenDmxPacket msg) {
        var level = Minecraft.getInstance().level;
        if (level == null) {
            return;
        }
        for (long panel : msg.panels) {
            if (level.getBlockEntity(BlockPos.of(panel)) instanceof DmxScreen.Panel screen) {
                screen.readDmx(msg.dimmer, msg.source, msg.testPattern);
            }
        }
    }
}
