package dev.nano.ndidisplays.block;

import dev.nano.ndidisplays.compat.concertstage.CscRoofs;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;

import javax.annotation.Nullable;

/**
 * Mount block of the arched LED screen. The renderer draws the arch from here with the configured
 * span, rise and height. Placed at an arched Concert Stage roof it takes the shape of that roof.
 */
public class ArchScreenBlock extends HorizontalDirectionalBlock implements EntityBlock {

    /**
     * True hides the mount hub: the block renders nothing and shrinks to a small hitbox, so
     * only the picture is visible. The hub can still be targeted (outline on hover) to reopen its config.
     */
    public static final net.minecraft.world.level.block.state.properties.BooleanProperty HIDDEN =
            net.minecraft.world.level.block.state.properties.BooleanProperty.create("hidden");

    private static final VoxelShape SHAPE = Block.box(4, 4, 4, 12, 12, 12);
    private static final VoxelShape SHAPE_HIDDEN = Block.box(6, 6, 6, 10, 10, 10);

    public ArchScreenBlock(Properties properties) {
        super(properties);
        registerDefaultState(stateDefinition.any()
                .setValue(FACING, Direction.NORTH)
                .setValue(HIDDEN, false));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FACING, HIDDEN);
    }

    @Override
    @Nullable
    public BlockState getStateForPlacement(BlockPlaceContext ctx) {
        return defaultBlockState().setValue(FACING, ctx.getHorizontalDirection().getOpposite());
    }

    /** Beside an arched roof the screen comes out bent to it, on the side of the roof it was placed from. */
    @Override
    public void setPlacedBy(Level level, BlockPos pos, BlockState state, @Nullable LivingEntity placer, ItemStack stack) {
        super.setPlacedBy(level, pos, state, placer, stack);
        if (level.isClientSide || !(level.getBlockEntity(pos) instanceof ArchScreenBlockEntity screen)) {
            return;
        }
        CscRoofs.Fit fit = CscRoofs.nearest(level, pos, state.getValue(FACING));
        if (fit != null) {
            screen.applyFit(fit);
            BlockState turned = state.setValue(FACING, fit.facing());
            level.setBlock(pos, turned, 3);
            level.sendBlockUpdated(pos, state, turned, 3);
        }
    }

    @Override
    public VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext ctx) {
        return state.getValue(HIDDEN) ? SHAPE_HIDDEN : SHAPE;
    }

    @Override
    public InteractionResult use(BlockState state, Level level, BlockPos pos, Player player,
                                 InteractionHand hand, BlockHitResult hit) {
        if (player.getItemInHand(hand).getItem() instanceof dev.nano.ndidisplays.item.NdiConfigCardItem) {
            if (!level.isClientSide && level.getBlockEntity(pos) instanceof ArchScreenBlockEntity screen) {
                String source = dev.nano.ndidisplays.item.NdiConfigCardItem
                        .storedSource(player.getItemInHand(hand));
                screen.applyNdiCard(source);
                level.sendBlockUpdated(pos, state, state, 3);
                player.displayClientMessage(net.minecraft.network.chat.Component.translatable(
                        "item.ndidisplays.ndi_config_card.applied", source), true);
            }
            return InteractionResult.sidedSuccess(level.isClientSide);
        }
        // Theatrical configuration card: patch the arch as a 2ch fixture (dimmer + source).
        if (DmxScreen.isTheatricalCard(player.getItemInHand(hand))) {
            if (!level.isClientSide && level.getBlockEntity(pos) instanceof ArchScreenBlockEntity screen) {
                DmxScreen.applyTheatricalCard(level, pos, state, player,
                        player.getItemInHand(hand), screen);
            }
            return InteractionResult.sidedSuccess(level.isClientSide);
        }
        if (level.isClientSide) {
            DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () ->
                    dev.nano.ndidisplays.client.ClientHooks.openArchScreenConfig(pos));
        }
        return InteractionResult.sidedSuccess(level.isClientSide);
    }

    @Override
    @Nullable
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new ArchScreenBlockEntity(pos, state);
    }
}
