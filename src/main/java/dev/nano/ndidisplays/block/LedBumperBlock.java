package dev.nano.ndidisplays.block;

import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

import javax.annotation.Nullable;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

/**
 * Flying bumper of an LED wall: the steel header bar bolted on top of the first row of
 * cabinets, the one point a real wall is lifted by. A square tube runs the width of the
 * cabinet under it, a pickup plate with a hole stands on the tube, and a bow shackle goes
 * through the hole for the hook of a chain hoist. Under a truss the shackle gives way to a
 * truss adapter: two straps up to a half-coupler on the bottom chord.
 *
 * <p>On a wall the bar sits in the cell above a cabinet, on the cabinet's own plane (the back
 * of the cell, like {@link LedPanelBlock}), so {@link #FACING} is the facing of the screen it
 * carries. {@link #FLAT}: the bar lies on top of an LED ceiling tile instead (picture facing
 * down), in the middle of its cell, and FACING only sets the direction it runs. Bumpers side by
 * side join into one bar ({@link #JOINED_LEFT}, {@link #JOINED_RIGHT}): splice plates bolt them
 * together and the end plates only close the outer ends.
 *
 * <p>The bar need not be right under the truss: straps ({@link LedBumperStrapBlock}, one block per
 * cell) reach up to {@link #MAX_DROP} cells further. A bare-handed right-click sets the height for
 * the whole run of bar ({@link BumperDrop}). Real blocks rather than one tall model, so the hoists
 * that move a rig block by block see the wall connected to its truss.
 *
 * <p>Concert Stage Craft carries it as a hoist load (namespace {@code ndi*} and the
 * {@code concertstage:hoist_load} tag) with the cabinets hanging under it, and draws its
 * hook down onto the shackle ({@link #shackleCrown}, see
 * {@link dev.nano.ndidisplays.compat.concertstage.CscHoists}).
 */
public class LedBumperBlock extends HorizontalDirectionalBlock {

    /** Another bumper of the same wall on the viewer's left: the left end plate goes. */
    public static final BooleanProperty JOINED_LEFT = BooleanProperty.create("joined_left");
    /** Another bumper of the same wall on the viewer's right. */
    public static final BooleanProperty JOINED_RIGHT = BooleanProperty.create("joined_right");
    /** A truss right above: the bar hangs on a truss adapter instead of a shackle. */
    public static final BooleanProperty CLAMPED = BooleanProperty.create("clamped");
    /** Hanging on straps: the adapter's straps run on into the cell above. Always {@link #CLAMPED} too. */
    public static final BooleanProperty EXTENDED = BooleanProperty.create("extended");
    /** Lying on top of an LED ceiling tile (screen facing down) rather than on a wall cabinet. */
    public static final BooleanProperty FLAT = BooleanProperty.create("flat");

    /**
     * Where the hook of a hoist bears, in the north-authored model frame (px): the inside of the
     * shackle bow, over the pickup hole, on the cabinet plane.
     */
    public static final double CROWN_X = 8.0, CROWN_Y = 7.4, CROWN_Z = 14.75;
    /** Tube centre (px, north frame) of a flat bar: the middle of the cell. */
    public static final double FLAT_Z = 8.0;

    /** Most strap cells between the bar's own cell and the truss. */
    public static final int MAX_DROP = 16;

    /** Shapes by facing, then [flat][clamped]. */
    private static final Map<Direction, VoxelShape[][]> SHAPES = new EnumMap<>(Direction.class);

    static {
        for (Direction d : Direction.Plane.HORIZONTAL) {
            VoxelShape[][] byKind = new VoxelShape[2][2];
            for (int flat = 0; flat < 2; flat++) {
                double zc = flat == 1 ? FLAT_Z : CROWN_Z;
                double z0 = Math.max(0, zc - 2.7), z1 = Math.min(16, zc + 2.4);   // front: lock levers
                VoxelShape bar = Shapes.or(box(d, 0, 0, z0, 16, 3.2, z1), box(d, 1.5, 3, zc - 1.2, 14.5, 5.6, zc + 1.2));
                byKind[flat][0] = Shapes.or(bar, box(d, 7.2, 3.6, Math.max(0, zc - 1.5), 8.8, 8.2, Math.min(16, zc + 1.5)));
                byKind[flat][1] = Shapes.or(bar, box(d, 6.9, 3.6, Math.max(0, zc - 1.5), 9.1, 16, Math.min(16, zc + 1.5)));
            }
            SHAPES.put(d, byKind);
        }
    }

    public LedBumperBlock(Properties properties) {
        super(properties);
        registerDefaultState(stateDefinition.any()
                .setValue(FACING, Direction.NORTH)
                .setValue(JOINED_LEFT, false)
                .setValue(JOINED_RIGHT, false)
                .setValue(CLAMPED, false)
                .setValue(EXTENDED, false)
                .setValue(FLAT, false));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FACING, JOINED_LEFT, JOINED_RIGHT, CLAMPED, EXTENDED, FLAT);
    }

    /**
     * North-authored box (px) turned to {@code facing}, the same turn as the blockstate's
     * {@code y} rotation: east is 90, south 180, west 270.
     */
    static VoxelShape box(Direction facing, double x0, double y0, double z0, double x1, double y1, double z1) {
        return switch (facing) {
            case SOUTH -> Block.box(16 - x1, y0, 16 - z1, 16 - x0, y1, 16 - z0);
            case EAST -> Block.box(16 - z1, y0, x0, 16 - z0, y1, x1);
            case WEST -> Block.box(z0, y0, 16 - x1, z1, y1, 16 - x0);
            default -> Block.box(x0, y0, z0, x1, y1, z1);
        };
    }

    /** A north-authored point (px) turned to {@code facing}, in blocks within the cell. */
    static Vec3 turn(Direction facing, double x, double y, double z) {
        return switch (facing) {
            case SOUTH -> new Vec3((16 - x) / 16.0, y / 16.0, (16 - z) / 16.0);
            case EAST -> new Vec3((16 - z) / 16.0, y / 16.0, x / 16.0);
            case WEST -> new Vec3(z / 16.0, y / 16.0, (16 - x) / 16.0);
            default -> new Vec3(x / 16.0, y / 16.0, z / 16.0);
        };
    }

    /** World point the hook of a hoist bears on when it carries this bumper. */
    public static Vec3 shackleCrown(BlockState state, BlockPos pos) {
        double z = state.getValue(FLAT) ? FLAT_Z : CROWN_Z;
        Vec3 local = turn(state.getValue(FACING), CROWN_X, CROWN_Y, z);
        return local.add(pos.getX(), pos.getY(), pos.getZ());
    }

    /**
     * The cell next to this bumper that is closest to its shackle: the bar hugs the back of its
     * own cell, so a hoist whose hook hangs one cell behind the screen line still reaches it.
     * A flat bar has its shackle in the middle of its cell: null.
     */
    @Nullable
    public static BlockPos cellBehind(BlockState state, BlockPos pos) {
        if (state.getValue(FLAT)) {
            return null;
        }
        return pos.relative(state.getValue(FACING).getOpposite());
    }

    public static boolean isBumper(BlockState state) {
        return state.getBlock() instanceof LedBumperBlock;
    }

    /**
     * A truss the bar can clamp to: Concert Stage Craft trusses, and any block of another mod
     * whose registry path names a truss (Theatrical's own pipes and trusses). Matched by name so
     * neither mod is a dependency.
     */
    public static boolean isTruss(BlockState state) {
        if (state.isAir() || state.getBlock() instanceof LedBumperBlock) {
            return false;
        }
        ResourceLocation key = BuiltInRegistries.BLOCK.getKey(state.getBlock());
        if (key.getNamespace().equals("minecraft")) {
            return false;
        }
        String path = key.getPath();
        return path.contains("truss") && !path.contains("base") && !path.contains("stair");
    }

    private BlockState connect(BlockState state, BlockGetter level, BlockPos pos) {
        Direction facing = state.getValue(FACING);
        Direction right = facing.getCounterClockWise();
        BlockState above = level.getBlockState(pos.above());
        boolean straps = LedBumperStrapBlock.matches(above, state);
        return state
                .setValue(JOINED_RIGHT, sameBar(level.getBlockState(pos.relative(right)), state))
                .setValue(JOINED_LEFT, sameBar(level.getBlockState(pos.relative(right.getOpposite())), state))
                .setValue(EXTENDED, straps)
                .setValue(CLAMPED, straps || isTruss(above));
    }

    /** Same run of bar: same direction and same placement (a flat bar runs either way). */
    static boolean sameBar(BlockState other, BlockState state) {
        if (!(other.getBlock() instanceof LedBumperBlock) || other.getValue(FLAT) != state.getValue(FLAT)) {
            return false;
        }
        Direction a = other.getValue(FACING), b = state.getValue(FACING);
        return state.getValue(FLAT) ? a.getAxis() == b.getAxis() : a == b;
    }

    @Override
    @Nullable
    public BlockState getStateForPlacement(BlockPlaceContext ctx) {
        BlockState below = ctx.getLevel().getBlockState(ctx.getClickedPos().below());
        Direction facing;
        boolean flat = false;
        if (below.getBlock() instanceof LedPanelBlock && !below.getValue(LedPanelBlock.DIAGONAL)) {
            facing = below.getValue(LedPanelBlock.FACING);      // the bar takes the plane of its cabinet
        } else if (below.getBlock() instanceof LedFloorBlock tile && tile.isCeiling()) {
            // on top of a ceiling tile (pixels facing down): the bar lies flat, running across the view
            flat = true;
            facing = ctx.getHorizontalDirection().getOpposite();
        } else if (below.getBlock() instanceof LedBumperBlock) {
            facing = below.getValue(FACING);
            flat = below.getValue(FLAT);
        } else {
            facing = ctx.getHorizontalDirection().getOpposite();
        }
        return connect(defaultBlockState().setValue(FACING, facing).setValue(FLAT, flat),
                ctx.getLevel(), ctx.getClickedPos());
    }

    @Override
    @SuppressWarnings("deprecation")
    public BlockState updateShape(BlockState state, Direction dir, BlockState neighbor, LevelAccessor level,
                                  BlockPos pos, BlockPos neighborPos) {
        return connect(state, level, pos);
    }

    /** Bare hand: lower the bar on its straps, or raise it when sneaking. */
    @Override
    @SuppressWarnings("deprecation")
    public InteractionResult use(BlockState state, Level level, BlockPos pos, Player player, InteractionHand hand,
                                 BlockHitResult hit) {
        if (hand != InteractionHand.MAIN_HAND || !player.getMainHandItem().isEmpty() || !player.mayBuild()) {
            return InteractionResult.PASS;
        }
        if (level instanceof ServerLevel server && server.mayInteract(player, pos)) {
            player.displayClientMessage(BumperDrop.adjust(server, pos, player.isSecondaryUseActive()), true);
        }
        return InteractionResult.sidedSuccess(level.isClientSide);
    }

    @Override
    public void appendHoverText(ItemStack stack, @Nullable BlockGetter level, List<Component> tooltip, TooltipFlag flag) {
        tooltip.add(Component.translatable("block.ndidisplays.led_bumper.desc").withStyle(ChatFormatting.GRAY));
        tooltip.add(Component.translatable("block.ndidisplays.led_bumper.desc2").withStyle(ChatFormatting.GRAY));
    }

    @Override
    @SuppressWarnings("deprecation")
    public VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext ctx) {
        return SHAPES.get(state.getValue(FACING))[state.getValue(FLAT) ? 1 : 0][state.getValue(CLAMPED) ? 1 : 0];
    }
}
