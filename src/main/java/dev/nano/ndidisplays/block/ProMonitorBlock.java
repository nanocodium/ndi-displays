package dev.nano.ndidisplays.block;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;

import javax.annotation.Nullable;

/**
 * The production monitor's chassis; the BER puts the live feed on its panel.
 *
 * <p>{@link #INVERTED}: hung upside down by its foot, the way a monitor is flown under a truss
 * (base plate clamped to the bottom chord, screen hanging below). Placed by clicking the
 * underside of a block. The chassis turns 180 degrees about the screen normal; the feed is
 * turned back so the picture still reads the right way up.
 */
public class ProMonitorBlock extends HorizontalDirectionalBlock implements EntityBlock {

    /** Hung by its foot under a truss or a ceiling: base plate up, screen down. */
    public static final BooleanProperty INVERTED = BooleanProperty.create("inverted");

    // Desk shape: foot on the floor, panel up to 12.25 px; z (x when turned east/west) 5.5..10.5.
    private static final VoxelShape SHAPE_NS = Block.box(0, 0, 5.5, 16, 12.25, 10.5);
    private static final VoxelShape SHAPE_EW = Block.box(5.5, 0, 0, 10.5, 12.25, 16);
    // Hung: the same box from the top of the cell down (the mesh is symmetric about its depth).
    private static final VoxelShape SHAPE_NS_INVERTED = Block.box(0, 3.75, 5.5, 16, 16, 10.5);
    private static final VoxelShape SHAPE_EW_INVERTED = Block.box(5.5, 3.75, 0, 10.5, 16, 16);

    public ProMonitorBlock(Properties properties) {
        super(properties);
        registerDefaultState(stateDefinition.any().setValue(FACING, Direction.NORTH).setValue(INVERTED, false));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FACING, INVERTED);
    }

    @Override
    @Nullable
    public BlockState getStateForPlacement(BlockPlaceContext ctx) {
        // Clicking the underside of a block (a truss chord, a ceiling) hangs the monitor from it.
        return defaultBlockState()
                // The mesh looks out of the side opposite FACING, so this turns the screen to the
                // placer. Turning the mesh instead would spin every monitor already placed.
                .setValue(FACING, ctx.getHorizontalDirection())
                .setValue(INVERTED, ctx.getClickedFace() == Direction.DOWN);
    }

    @Override
    public VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext ctx) {
        boolean ew = state.getValue(FACING).getAxis() == Direction.Axis.X;
        if (state.getValue(INVERTED)) {
            return ew ? SHAPE_EW_INVERTED : SHAPE_NS_INVERTED;
        }
        return ew ? SHAPE_EW : SHAPE_NS;
    }

    @Override
    public InteractionResult use(BlockState state, Level level, BlockPos pos, Player player,
                                 InteractionHand hand, BlockHitResult hit) {
        return configure(level, pos, player, hand);
    }

    /** A card in hand sets the source; anything else opens the settings. Shared with the ultrawide. */
    static InteractionResult configure(Level level, BlockPos pos, Player player, InteractionHand hand) {
        if (player.getItemInHand(hand).getItem() instanceof dev.nano.ndidisplays.item.NdiConfigCardItem) {
            if (!level.isClientSide && level.getBlockEntity(pos) instanceof ProMonitorBlockEntity mon) {
                String source = dev.nano.ndidisplays.item.NdiConfigCardItem
                        .storedSource(player.getItemInHand(hand));
                mon.applyNdiCard(source);
                level.sendBlockUpdated(pos, mon.getBlockState(), mon.getBlockState(), 3);
                player.displayClientMessage(net.minecraft.network.chat.Component.translatable(
                        "item.ndidisplays.ndi_config_card.applied", source), true);
            }
            return InteractionResult.sidedSuccess(level.isClientSide);
        }
        if (level.isClientSide) {
            DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () ->
                    dev.nano.ndidisplays.client.ClientHooks.openProMonitor(pos));
        }
        return InteractionResult.sidedSuccess(level.isClientSide);
    }

    @Override
    @Nullable
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new ProMonitorBlockEntity(pos, state);
    }
}
