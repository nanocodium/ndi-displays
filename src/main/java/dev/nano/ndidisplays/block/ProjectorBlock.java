package dev.nano.ndidisplays.block;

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
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;

import javax.annotation.Nullable;

/**
 * The video projector head. The block is the fixture body; the picture is thrown into the world
 * by the renderer. Placement aims it the way the player is looking (pitch included), and the
 * config GUI takes over from there — this is a lens on a stick, everything interesting is in
 * {@link ProjectorBlockEntity}.
 */
public class ProjectorBlock extends HorizontalDirectionalBlock implements EntityBlock {

    /**
     * Flown from the block above: in a fly frame, clamped to the chords of a truss. Concert Stage
     * looks for a state of this name to tell gear that hangs on a rig from gear that stands under it.
     */
    public static final BooleanProperty HANGING = BooleanProperty.create("hanging");

    private static final VoxelShape SHAPE = Block.box(0, 0, 0, 16, 13, 16);
    private static final VoxelShape SHAPE_HANGING = Block.box(0, 0, 0, 16, 16, 16);

    public ProjectorBlock(Properties properties) {
        super(properties);
        registerDefaultState(stateDefinition.any().setValue(FACING, Direction.NORTH)
                .setValue(HANGING, false));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FACING, HANGING);
    }

    @Override
    @Nullable
    public BlockState getStateForPlacement(BlockPlaceContext ctx) {
        return defaultBlockState().setValue(FACING, ctx.getHorizontalDirection())
                .setValue(HANGING, ctx.getClickedFace() == Direction.DOWN);
    }

    /** The pan that points the lens straight away from the back of the mount. */
    public static float straightYaw(BlockState state) {
        return state.getValue(FACING).toYRot();
    }

    @Override
    public void setPlacedBy(Level level, BlockPos pos, BlockState state, @Nullable LivingEntity by,
                            ItemStack stack) {
        super.setPlacedBy(level, pos, state, by, stack);
        // Always level and square to the grid, pointing the way the placer faces; it is trimmed from there.
        if (!level.isClientSide && level.getBlockEntity(pos) instanceof ProjectorBlockEntity projector) {
            projector.initAim(straightYaw(state), 0.0F);
            level.sendBlockUpdated(pos, state, state, 3);
        }
    }

    @Override
    public VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext ctx) {
        return state.getValue(HANGING) ? SHAPE_HANGING : SHAPE;
    }

    @Override
    public InteractionResult use(BlockState state, Level level, BlockPos pos, Player player,
                                 InteractionHand hand, BlockHitResult hit) {
        if (player.getItemInHand(hand).getItem() instanceof dev.nano.ndidisplays.item.NdiConfigCardItem) {
            if (!level.isClientSide && level.getBlockEntity(pos) instanceof ProjectorBlockEntity projector) {
                String source = dev.nano.ndidisplays.item.NdiConfigCardItem
                        .storedSource(player.getItemInHand(hand));
                projector.applyNdiCard(source);
                level.sendBlockUpdated(pos, state, state, 3);
                player.displayClientMessage(net.minecraft.network.chat.Component.translatable(
                        "item.ndidisplays.ndi_config_card.applied", source), true);
            }
            return InteractionResult.sidedSuccess(level.isClientSide);
        }
        if (level.isClientSide) {
            DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () ->
                    dev.nano.ndidisplays.client.ClientHooks.openProjectorConfig(pos));
        }
        return InteractionResult.sidedSuccess(level.isClientSide);
    }

    @Override
    @Nullable
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new ProjectorBlockEntity(pos, state);
    }
}
