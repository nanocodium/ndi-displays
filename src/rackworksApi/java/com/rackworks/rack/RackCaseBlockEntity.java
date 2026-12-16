package com.rackworks.rack;

import com.rackworks.signal.SignalNode;
import net.minecraft.core.BlockPos;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;

public class RackCaseBlockEntity extends BlockEntity {
    public RackCaseBlockEntity(BlockEntityType<?> type, BlockPos pos, BlockState state) {
        super(type, pos, state);
    }

    public native int slots();

    public native ItemStack unitAt(int bottom);

    public native SignalNode signalNode(int sub);

    public native boolean sideOpen(boolean rear);
}
