package dev.nano.ndidisplays.block;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.StringRepresentable;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

import javax.annotation.Nullable;

/**
 * A 32:9 curved monitor, three blocks wide. The middle block holds the settings (it shares the
 * {@link ProMonitorBlockEntity}) and draws the whole picture; the outer two are its wings. The
 * screen looks out of the FACING side, towards whoever placed it.
 */
public class UltrawideMonitorBlock extends HorizontalDirectionalBlock implements EntityBlock {

    /** Left and right as seen by somebody looking at the screen. */
    public enum Part implements StringRepresentable {
        LEFT, CENTER, RIGHT;

        @Override
        public String getSerializedName() {
            return name().toLowerCase(java.util.Locale.ROOT);
        }
    }

    public static final EnumProperty<Part> PART = EnumProperty.create("part", Part.class);

    public UltrawideMonitorBlock(Properties properties) {
        super(properties);
        registerDefaultState(stateDefinition.any().setValue(FACING, Direction.NORTH).setValue(PART, Part.CENTER));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FACING, PART);
    }

    /** Towards the viewer's left. */
    private static Direction left(BlockState state) {
        return state.getValue(FACING).getClockWise();
    }

    public static BlockPos center(BlockState state, BlockPos pos) {
        return switch (state.getValue(PART)) {
            case LEFT -> pos.relative(left(state).getOpposite());
            case CENTER -> pos;
            case RIGHT -> pos.relative(left(state));
        };
    }

    @Override
    @Nullable
    public BlockState getStateForPlacement(BlockPlaceContext ctx) {
        BlockState state = defaultBlockState().setValue(FACING, ctx.getHorizontalDirection().getOpposite());
        for (Direction side : new Direction[]{left(state), left(state).getOpposite()}) {
            BlockPos pos = ctx.getClickedPos().relative(side);
            if (!ctx.getLevel().getWorldBorder().isWithinBounds(pos)
                    || !ctx.getLevel().getBlockState(pos).canBeReplaced(ctx)) {
                return null;
            }
        }
        return state;
    }

    @Override
    public void setPlacedBy(Level level, BlockPos pos, BlockState state, @Nullable LivingEntity by, ItemStack stack) {
        super.setPlacedBy(level, pos, state, by, stack);
        if (!level.isClientSide) {
            level.setBlock(pos.relative(left(state)), state.setValue(PART, Part.LEFT), 3);
            level.setBlock(pos.relative(left(state).getOpposite()), state.setValue(PART, Part.RIGHT), 3);
        }
    }

    @Override
    public BlockState updateShape(BlockState state, Direction side, BlockState neighbour, LevelAccessor level,
                                  BlockPos pos, BlockPos neighbourPos) {
        Part part = state.getValue(PART);
        Direction left = left(state);
        Part expected = null;
        if (side == left && part != Part.LEFT) {
            expected = part == Part.CENTER ? Part.LEFT : Part.CENTER;
        } else if (side == left.getOpposite() && part != Part.RIGHT) {
            expected = part == Part.CENTER ? Part.RIGHT : Part.CENTER;
        }
        if (expected != null && !neighbour.equals(state.setValue(PART, expected))) {
            return Blocks.AIR.defaultBlockState();
        }
        return super.updateShape(state, side, neighbour, level, pos, neighbourPos);
    }

    /** Only the middle drops the monitor; in creative it must go first, quietly. */
    @Override
    public void playerWillDestroy(Level level, BlockPos pos, BlockState state, Player player) {
        if (!level.isClientSide && player.isCreative() && state.getValue(PART) != Part.CENTER) {
            BlockPos center = center(state, pos);
            BlockState there = level.getBlockState(center);
            if (there.equals(state.setValue(PART, Part.CENTER))) {
                level.setBlock(center, Blocks.AIR.defaultBlockState(), 35);
            }
        }
        super.playerWillDestroy(level, pos, state, player);
    }

    /** The glass curves towards the viewer at the ends, so the wings reach further forward. */
    private static VoxelShape shape(Direction facing, double front, double back) {
        return switch (facing) {
            case SOUTH -> Block.box(0, 0, 16 - back, 16, 16, 16 - front);
            case EAST -> Block.box(16 - back, 0, 0, 16 - front, 16, 16);
            case WEST -> Block.box(front, 0, 0, back, 16, 16);
            default -> Block.box(0, 0, front, 16, 16, back);
        };
    }

    @Override
    public VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext ctx) {
        return state.getValue(PART) == Part.CENTER
                ? shape(state.getValue(FACING), 9, 16) : shape(state.getValue(FACING), 4, 13);
    }

    @Override
    public InteractionResult use(BlockState state, Level level, BlockPos pos, Player player,
                                 InteractionHand hand, BlockHitResult hit) {
        return ProMonitorBlock.configure(level, center(state, pos), player, hand);
    }

    @Override
    @Nullable
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return state.getValue(PART) == Part.CENTER ? new ProMonitorBlockEntity(pos, state) : null;
    }
}
