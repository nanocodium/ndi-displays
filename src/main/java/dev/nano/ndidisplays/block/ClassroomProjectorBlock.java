package dev.nano.ndidisplays.block;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * A classroom's projector. Clicked onto a ceiling, the block is where the pole is fixed and the
 * projector hangs below it, as far down as the pole is set to; otherwise it is on a table stand.
 */
public class ClassroomProjectorBlock extends ProjectorBlock {

    private static final VoxelShape STAND = Block.box(4, 0, 4, 12, 9, 12);

    public ClassroomProjectorBlock(Properties properties) {
        super(properties);
    }

    @Override
    public VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext ctx) {
        if (!state.getValue(HANGING)) {
            return STAND;
        }
        double axle = level.getBlockEntity(pos) instanceof ProjectorBlockEntity be ? be.axle()
                : 1.0 - ProjectorBlockEntity.DEFAULT_POLE;
        // Only its own block can be clicked: the pole, and what is left of the projector up here.
        double bottom = Math.max(0.0, Math.min(10.0, axle * 16.0 - 3.5));
        return Block.box(4, bottom, 4, 12, 16, 12);
    }
}
