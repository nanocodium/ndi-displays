package dev.nano.ndidisplays.compat.rackworks;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;

import javax.annotation.Nullable;
import java.util.Arrays;
import java.util.List;

/**
 * Video gear with SDI sockets on it. The sockets only work with RackWorks installed, whose BNC cables
 * go into them: what is plugged into an input is put on it, under the sender's NDI name. Without
 * RackWorks this is a plain block entity.
 */
public abstract class VideoBlockEntity extends BlockEntity {

    @Nullable
    private final VideoSockets sockets = RackworksCompat.sockets(this);
    /** What each input was last given by its cable, "" with nothing plugged in. */
    private final String[] cabled;
    private boolean chunkLeft;

    protected VideoBlockEntity(BlockEntityType<?> type, BlockPos pos, BlockState state, int inputs) {
        super(type, pos, state);
        cabled = new String[inputs];
        Arrays.fill(cabled, "");
    }

    /** The sockets on the model. Must not change while the block stands. */
    public abstract List<Jack> jacks();

    /** The way the model is turned. */
    public abstract Direction jackFacing();

    /** Where the sockets are now, for gear that moves on its mount; null while they are where {@link #jacks} says. */
    @Nullable
    public org.joml.Matrix4f jackPose() {
        return null;
    }

    /** The NDI name of what comes out of this, or "". */
    public String videoOut() {
        return "";
    }

    /** A cable brought {@code name} to an input, or "" when it was pulled; {@code before} is what it brought until now. */
    protected void videoIn(int input, String name, String before) {
    }

    @Nullable
    public final VideoSockets sockets() {
        return sockets;
    }

    /** What a cable brings to an input (from 0), or "". */
    public final String cabled(int input) {
        return input >= 0 && input < cabled.length ? cabled[input] : "";
    }

    final void setCabled(int input, String name) {
        if (input < cabled.length && !cabled[input].equals(name)) {
            String before = cabled[input];
            cabled[input] = name;
            videoIn(input, name, before);
        }
    }

    /** The name this sends under may have changed: tell whatever is on the other end of its cables. */
    protected final void videoOutChanged() {
        if (sockets != null && level != null && !level.isClientSide) {
            sockets.renamed();
        }
    }

    /** The block's render box, stretched over the cables that hang from it. */
    protected final AABB withCables(AABB box) {
        return sockets == null ? box : sockets.around(box);
    }

    @Override
    protected void saveAdditional(CompoundTag tag) {
        super.saveAdditional(tag);
        if (sockets != null) {
            sockets.save(tag);
            for (int i = 0; i < cabled.length; i++) {
                if (!cabled[i].isEmpty()) {
                    tag.putString("Cabled" + i, cabled[i]);
                }
            }
        }
    }

    @Override
    public void load(CompoundTag tag) {
        super.load(tag);
        if (sockets != null) {
            sockets.load(tag);
            for (int i = 0; i < cabled.length; i++) {
                cabled[i] = tag.getString("Cabled" + i);
            }
        }
    }

    @Override
    public void onLoad() {
        super.onLoad();
        chunkLeft = false;
        if (sockets != null) {
            sockets.loaded();
        }
    }

    @Override
    public void onChunkUnloaded() {
        super.onChunkUnloaded();
        chunkLeft = true;
    }

    @Override
    public void setRemoved() {
        super.setRemoved();
        if (sockets != null) {
            sockets.gone(!chunkLeft);
        }
    }
}
