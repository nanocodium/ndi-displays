package dev.nano.ndidisplays.block;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

import java.util.EnumMap;
import java.util.Map;

/**
 * A confidence monitor in a floor wedge: lies on the stage and looks up at whoever stands behind
 * it. The same screen and settings as the {@link ProMonitorBlock}, but it is never hung.
 */
public class WedgeMonitorBlock extends ProMonitorBlock {

    /** Three steps down the slope, as the mesh lies for FACING north (glass to the south). */
    private static final double[][] STEPS = {{2.2, 7.4, 8.0}, {8.0, 5.8, 11.0}, {11.0, 3.2, 14.3}};
    private static final Map<Direction, VoxelShape> SHAPES = new EnumMap<>(Direction.class);

    static {
        for (Direction facing : Direction.Plane.HORIZONTAL) {
            VoxelShape shape = Shapes.empty();
            for (double[] s : STEPS) {
                shape = Shapes.or(shape, switch (facing) {
                    case EAST -> Block.box(16 - s[2], 0, 0, 16 - s[0], s[1], 16);
                    case SOUTH -> Block.box(0, 0, 16 - s[2], 16, s[1], 16 - s[0]);
                    case WEST -> Block.box(s[0], 0, 0, s[2], s[1], 16);
                    default -> Block.box(0, 0, s[0], 16, s[1], s[2]);
                });
            }
            SHAPES.put(facing, shape);
        }
    }

    public WedgeMonitorBlock(Properties properties) {
        super(properties);
    }

    @Override
    public BlockState getStateForPlacement(BlockPlaceContext ctx) {
        return defaultBlockState().setValue(FACING, ctx.getHorizontalDirection());
    }

    @Override
    public VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext ctx) {
        return SHAPES.get(state.getValue(FACING));
    }
}
