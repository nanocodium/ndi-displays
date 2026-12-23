package dev.nano.ndidisplays.item;

import dev.nano.ndidisplays.block.ProjectionScreenBlockEntity;
import dev.nano.ndidisplays.block.ProjectionScreenBlockEntity.Motor;
import dev.nano.ndidisplays.net.NetworkHandler;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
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
import java.util.ArrayList;
import java.util.List;

/**
 * The radio handset of the projection screens. Tap a screen to pair it, tap it again to forget it;
 * right-click the air for the keys, sneaking for one press without looking: down, stop, up.
 */
public class ScreenRemoteItem extends Item {

    public static final int MAX_SCREENS = 16;

    private static final String SCREENS = "Screens";
    private static final String DIMENSION = "ScreensDim";

    public ScreenRemoteItem(Properties properties) {
        super(properties);
    }

    /** Pairs a screen, or forgets one that was paired. @return what to tell the player */
    public static Component pair(ItemStack stack, Level level, BlockPos pos) {
        List<BlockPos> screens = new ArrayList<>(paired(stack, level));
        String key;
        if (screens.remove(pos)) {
            key = "item.ndidisplays.screen_remote.forgot";
        } else if (screens.size() >= MAX_SCREENS) {
            key = "item.ndidisplays.screen_remote.full";
        } else {
            screens.add(pos.immutable());
            key = "item.ndidisplays.screen_remote.paired";
        }
        CompoundTag tag = stack.getOrCreateTag();
        tag.putLongArray(SCREENS, screens.stream().mapToLong(BlockPos::asLong).toArray());
        tag.putString(DIMENSION, level.dimension().location().toString());
        return Component.translatable(key, screens.size());
    }

    /** The screens this remote works in that world. */
    public static List<BlockPos> paired(ItemStack stack, Level level) {
        CompoundTag tag = stack.getTag();
        if (!(stack.getItem() instanceof ScreenRemoteItem) || tag == null
                || !tag.getString(DIMENSION).equals(level.dimension().location().toString())) {
            return List.of();
        }
        return java.util.Arrays.stream(tag.getLongArray(SCREENS)).limit(MAX_SCREENS).mapToObj(BlockPos::of).toList();
    }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        ItemStack stack = player.getItemInHand(hand);
        List<BlockPos> screens = paired(stack, level);
        if (screens.isEmpty()) {
            if (level.isClientSide) {
                player.displayClientMessage(Component.translatable("item.ndidisplays.screen_remote.unpaired"), true);
            }
            return InteractionResultHolder.fail(stack);
        }
        if (player.isShiftKeyDown()) {
            if (player instanceof ServerPlayer operator) {
                operator.displayClientMessage(Component.translatable(press(operator, screens)), true);
            }
        } else if (level.isClientSide) {
            DistExecutor.unsafeRunWhenOn(Dist.CLIENT,
                    () -> () -> dev.nano.ndidisplays.client.ClientHooks.openScreenRemote(screens));
        }
        return InteractionResultHolder.sidedSuccess(stack, level.isClientSide);
    }

    /** One key for everything: stops what runs, else sends the screens to the other end. */
    private static String press(ServerPlayer player, List<BlockPos> positions) {
        List<ProjectionScreenBlockEntity> screens = new ArrayList<>();
        for (BlockPos pos : positions) {
            if (NetworkHandler.mayOperateRemote(player, pos)
                    && player.level().getBlockEntity(pos) instanceof ProjectionScreenBlockEntity screen) {
                screens.add(screen);
            }
        }
        if (screens.isEmpty()) {
            return "item.ndidisplays.screen_remote.no_signal";
        }
        Motor way = screens.stream().anyMatch(ProjectionScreenBlockEntity::isMoving) ? Motor.STOP
                : screens.stream().allMatch(ProjectionScreenBlockEntity::isUp) ? Motor.DOWN : Motor.UP;
        screens.forEach(screen -> screen.run(way));
        return "item.ndidisplays.screen_remote." + way.name().toLowerCase(java.util.Locale.ROOT);
    }

    @Override
    public void appendHoverText(ItemStack stack, @Nullable Level level, List<Component> tooltip, TooltipFlag flag) {
        int count = level == null ? 0 : paired(stack, level).size();
        tooltip.add(count == 0
                ? Component.translatable("item.ndidisplays.screen_remote.unpaired").withStyle(ChatFormatting.GRAY)
                : Component.translatable("item.ndidisplays.screen_remote.count", count).withStyle(ChatFormatting.AQUA));
        tooltip.add(Component.translatable("item.ndidisplays.screen_remote.desc").withStyle(ChatFormatting.GRAY));
        tooltip.add(Component.translatable("item.ndidisplays.screen_remote.desc2").withStyle(ChatFormatting.GRAY));
    }
}
