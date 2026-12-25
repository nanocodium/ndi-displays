package dev.nano.ndidisplays.block;

import dev.nano.ndidisplays.NdiDisplays;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * One cell of the straps between an {@link LedBumperBlock LED bumper} and the truss above it. Has no
 * item: {@link BumperDrop} puts it there. A column only stands whole, bar below and truss above; when
 * either goes, or a strap is broken, the rest goes too and the bar gets its shackle back.
 */
public class LedBumperStrapBlock extends HorizontalDirectionalBlock {

    public static final BooleanProperty FLAT = LedBumperBlock.FLAT;
    /** The top cell, with the half-coupler on the truss. */
    public static final BooleanProperty CLAMPED = LedBumperBlock.CLAMPED;

    public LedBumperStrapBlock(Properties properties) {
        super(properties);
        registerDefaultState(stateDefinition.any()
                .setValue(FACING, Direction.NORTH).setValue(FLAT, false).setValue(CLAMPED, false));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FACING, FLAT, CLAMPED);
    }

    /** The strap cell that belongs above {@code bar}. */
    static BlockState over(BlockState bar, boolean top) {
        return NdiDisplays.LED_BUMPER_STRAP.get().defaultBlockState()
                .setValue(FACING, bar.getValue(FACING))
                .setValue(FLAT, bar.getValue(FLAT))
                .setValue(CLAMPED, top);
    }

    /** Is {@code strap} a strap in line with this bar or strap? */
    static boolean matches(BlockState strap, BlockState other) {
        return strap.getBlock() instanceof LedBumperStrapBlock
                && strap.getValue(FACING) == other.getValue(FACING) && strap.getValue(FLAT) == other.getValue(FLAT);
    }

    @Override
    @SuppressWarnings("deprecation")
    public BlockState updateShape(BlockState state, Direction dir, BlockState neighbor, LevelAccessor level,
                                  BlockPos pos, BlockPos neighborPos) {
        if (dir == Direction.DOWN) {
            boolean bar = LedBumperBlock.isBumper(neighbor) && neighbor.getValue(FACING) == state.getValue(FACING)
                    && neighbor.getValue(FLAT) == state.getValue(FLAT);
            return bar || matches(neighbor, state) ? state : Blocks.AIR.defaultBlockState();
        }
        if (dir == Direction.UP) {
            boolean truss = LedBumperBlock.isTruss(neighbor);
            return truss || matches(neighbor, state) ? state.setValue(CLAMPED, truss) : Blocks.AIR.defaultBlockState();
        }
        return state;
    }

    /** The straps answer to the same click as the bar they hold. */
    @Override
    @SuppressWarnings("deprecation")
    public InteractionResult use(BlockState state, Level level, BlockPos pos, Player player, InteractionHand hand,
                                 BlockHitResult hit) {
        BlockPos bar = pos;
        for (int i = 0; i < LedBumperBlock.MAX_DROP && level.getBlockState(bar).is(this); i++) {
            bar = bar.below();
        }
        BlockState below = level.getBlockState(bar);
        return LedBumperBlock.isBumper(below) ? below.use(level, player, hand, hit.withPosition(bar)) : InteractionResult.PASS;
    }

    @Override
    public ItemStack getCloneItemStack(BlockGetter level, BlockPos pos, BlockState state) {
        return new ItemStack(NdiDisplays.LED_BUMPER_ITEM.get());
    }

    @Override
    @SuppressWarnings("deprecation")
    public VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext ctx) {
        double z = state.getValue(FLAT) ? LedBumperBlock.FLAT_Z : LedBumperBlock.CROWN_Z;
        return LedBumperBlock.box(state.getValue(FACING), 6.9, 0, z - 1.5, 9.1, 16, Math.min(16, z + 1.5));
    }
}
