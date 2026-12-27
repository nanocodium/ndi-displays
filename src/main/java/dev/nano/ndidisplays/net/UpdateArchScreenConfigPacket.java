package dev.nano.ndidisplays.net;

import dev.nano.ndidisplays.block.ArchScreenBlock;
import dev.nano.ndidisplays.block.ArchScreenBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/**
 * Client → server: full configuration of one arched screen. Values are re-clamped
 * server side in {@link ArchScreenBlockEntity#applyConfig}.
 */
public record UpdateArchScreenConfigPacket(BlockPos pos, String source, int pxPerBlock, float brightness,
                                           int pattern, float span, float rise, float bandHeight,
                                           boolean filled, float sideOffset, float upOffset, float outOffset,
                                           Direction facing, boolean hideMount) {

    public static void encode(UpdateArchScreenConfigPacket msg, FriendlyByteBuf buf) {
        buf.writeBlockPos(msg.pos);
        buf.writeUtf(msg.source, 256);
        buf.writeVarInt(msg.pxPerBlock);
        buf.writeFloat(msg.brightness);
        buf.writeVarInt(msg.pattern);
        buf.writeFloat(msg.span);
        buf.writeFloat(msg.rise);
        buf.writeFloat(msg.bandHeight);
        buf.writeBoolean(msg.filled);
        buf.writeFloat(msg.sideOffset);
        buf.writeFloat(msg.upOffset);
        buf.writeFloat(msg.outOffset);
        buf.writeByte(msg.facing.get2DDataValue());
        buf.writeBoolean(msg.hideMount);
    }

    public static UpdateArchScreenConfigPacket decode(FriendlyByteBuf buf) {
        return new UpdateArchScreenConfigPacket(
                buf.readBlockPos(),
                buf.readUtf(256),
                buf.readVarInt(),
                buf.readFloat(),
                buf.readVarInt(),
                buf.readFloat(),
                buf.readFloat(),
                buf.readFloat(),
                buf.readBoolean(),
                buf.readFloat(),
                buf.readFloat(),
                buf.readFloat(),
                Direction.from2DDataValue(buf.readByte()),
                buf.readBoolean());
    }

    public static void handle(UpdateArchScreenConfigPacket msg, Supplier<NetworkEvent.Context> ctx) {
        ctx.get().enqueueWork(() -> {
            ServerPlayer player = ctx.get().getSender();
            if (player == null) {
                return;
            }
            ServerLevel level = player.serverLevel();
            if (!NetworkHandler.mayConfigure(player, msg.pos)) {
                return;
            }
            if (!(level.getBlockEntity(msg.pos) instanceof ArchScreenBlockEntity screen)) {
                return;
            }
            screen.applyConfig(msg.source, msg.pxPerBlock, msg.brightness, msg.pattern, msg.span, msg.rise,
                    msg.bandHeight, msg.filled, msg.sideOffset, msg.upOffset, msg.outOffset);
            // Same block, new state: the block entity survives the swap.
            BlockState state = level.getBlockState(msg.pos)
                    .setValue(ArchScreenBlock.FACING, msg.facing)
                    .setValue(ArchScreenBlock.HIDDEN, msg.hideMount);
            level.setBlock(msg.pos, state, 3);
            level.sendBlockUpdated(msg.pos, state, state, 3);
        });
        ctx.get().setPacketHandled(true);
    }
}
