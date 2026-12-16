package dev.nano.ndidisplays.item;

import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.Level;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;

import javax.annotation.Nullable;
import java.util.List;

/** Drives a jib or a dolly from a distance, and aims any camera. Right-click a camera to link it. */
public class CameraRemoteItem extends Item {

    private static final String CAMERA = "Camera";
    private static final String DIMENSION = "CameraDim";

    public CameraRemoteItem(Properties properties) {
        super(properties);
    }

    public static void link(ItemStack stack, Level level, BlockPos pos) {
        CompoundTag tag = stack.getOrCreateTag();
        tag.putLong(CAMERA, pos.asLong());
        tag.putString(DIMENSION, level.dimension().location().toString());
    }

    /** The camera this remote works in that world, if it has one there. */
    @Nullable
    public static BlockPos linked(ItemStack stack, Level level) {
        CompoundTag tag = stack.getTag();
        return stack.getItem() instanceof CameraRemoteItem && tag != null && tag.contains(CAMERA)
                && tag.getString(DIMENSION).equals(level.dimension().location().toString())
                ? BlockPos.of(tag.getLong(CAMERA)) : null;
    }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        ItemStack stack = player.getItemInHand(hand);
        BlockPos camera = linked(stack, level);
        if (camera == null) {
            if (level.isClientSide) {
                player.displayClientMessage(Component.translatable("item.ndidisplays.camera_remote.unlinked"), true);
            }
            return InteractionResultHolder.fail(stack);
        }
        if (level.isClientSide) {
            DistExecutor.unsafeRunWhenOn(Dist.CLIENT,
                    () -> () -> dev.nano.ndidisplays.client.ClientHooks.openCameraRemote(camera));
        }
        return InteractionResultHolder.sidedSuccess(stack, level.isClientSide);
    }

    @Override
    public void appendHoverText(ItemStack stack, @Nullable Level level, List<Component> tooltip, TooltipFlag flag) {
        BlockPos camera = level == null ? null : linked(stack, level);
        tooltip.add(camera == null
                ? Component.translatable("item.ndidisplays.camera_remote.unlinked").withStyle(ChatFormatting.GRAY)
                : Component.translatable("item.ndidisplays.camera_remote.linked", camera.toShortString())
                        .withStyle(ChatFormatting.AQUA));
        tooltip.add(Component.translatable("item.ndidisplays.camera_remote.desc").withStyle(ChatFormatting.GRAY));
    }
}
