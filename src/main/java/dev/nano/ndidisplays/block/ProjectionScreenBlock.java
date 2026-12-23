package dev.nano.ndidisplays.block;

import dev.nano.ndidisplays.item.ScreenRemoteItem;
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
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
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
 * The middle of a motorised projection screen's case; the rest of the case and the cloth reach out of
 * the block. FACING is the way the white side looks. Everything interesting is in
 * {@link ProjectionScreenBlockEntity}.
 */
public class ProjectionScreenBlock extends HorizontalDirectionalBlock implements EntityBlock {

    /** Under a ceiling or a truss, not on a wall. Concert Stage goes by this name too, see {@link ProjectorBlock#HANGING}. */
    public static final BooleanProperty HANGING = ProjectorBlock.HANGING;

    private static final VoxelShape ACROSS_X = Block.box(0, 11, 4, 16, 16, 12);
    private static final VoxelShape ACROSS_Z = Block.box(4, 11, 0, 12, 16, 16);
    private static final VoxelShape WALL_SOUTH = Block.box(0, 11, 0, 16, 16, 5);
    private static final VoxelShape WALL_NORTH = Block.box(0, 11, 11, 16, 16, 16);
    private static final VoxelShape WALL_EAST = Block.box(0, 11, 0, 5, 16, 16);
    private static final VoxelShape WALL_WEST = Block.box(11, 11, 0, 16, 16, 16);

    public ProjectionScreenBlock(Properties properties) {
        super(properties);
        registerDefaultState(stateDefinition.any().setValue(FACING, Direction.NORTH).setValue(HANGING, true));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FACING, HANGING);
    }

    /** Flat against a wall that was clicked, or hung with the white side towards whoever puts it up. */
    @Override
    @Nullable
    public BlockState getStateForPlacement(BlockPlaceContext ctx) {
        Direction face = ctx.getClickedFace();
        boolean wall = face.getAxis().isHorizontal();
        return defaultBlockState().setValue(HANGING, !wall)
                .setValue(FACING, wall ? face : ctx.getHorizontalDirection().getOpposite());
    }

    @Override
    public VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext ctx) {
        Direction facing = state.getValue(FACING);
        if (state.getValue(HANGING)) {
            return facing.getAxis() == Direction.Axis.Z ? ACROSS_X : ACROSS_Z;
        }
        return switch (facing) {
            case SOUTH -> WALL_SOUTH;
            case EAST -> WALL_EAST;
            case WEST -> WALL_WEST;
            default -> WALL_NORTH;
        };
    }

    /** Drawn by its renderer alone. Rigs in flight only send such blocks' data along. */
    @Override
    public RenderShape getRenderShape(BlockState state) {
        return RenderShape.ENTITYBLOCK_ANIMATED;
    }

    @Override
    public InteractionResult use(BlockState state, Level level, BlockPos pos, Player player,
                                 InteractionHand hand, BlockHitResult hit) {
        if (player.getItemInHand(hand).getItem() instanceof ScreenRemoteItem) {
            if (!level.isClientSide) {
                player.displayClientMessage(ScreenRemoteItem.pair(player.getItemInHand(hand), level, pos), true);
            }
            return InteractionResult.sidedSuccess(level.isClientSide);
        }
        if (level.isClientSide) {
            DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () ->
                    dev.nano.ndidisplays.client.ClientHooks.openProjectionScreen(pos));
        }
        return InteractionResult.sidedSuccess(level.isClientSide);
    }

    @Override
    public void onPlace(BlockState state, Level level, BlockPos pos, BlockState old, boolean moving) {
        super.onPlace(state, level, pos, old, moving);
        trigger(level, pos);
    }

    @Override
    public void neighborChanged(BlockState state, Level level, BlockPos pos, Block block, BlockPos from, boolean moving) {
        super.neighborChanged(state, level, pos, block, from, moving);
        trigger(level, pos);
    }

    private static void trigger(Level level, BlockPos pos) {
        if (!level.isClientSide && level.getBlockEntity(pos) instanceof ProjectionScreenBlockEntity screen) {
            screen.redstone(level.hasNeighborSignal(pos));
        }
    }

    @Override
    @Nullable
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new ProjectionScreenBlockEntity(pos, state);
    }

    /** Only for the sound of the motor; the cloth needs no ticking. */
    @Override
    @Nullable
    public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level, BlockState state, BlockEntityType<T> type) {
        return !level.isClientSide ? null : (at, pos, st, be) -> {
            if (be instanceof ProjectionScreenBlockEntity screen && screen.isMoving()) {
                dev.nano.ndidisplays.client.ClientHooks.projectionScreenMotor(screen);
            }
        };
    }
}
