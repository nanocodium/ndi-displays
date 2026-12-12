package dev.nano.ndidisplays.compat.rackworks;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.phys.AABB;

/** What RackWorks does with one block's sockets, without naming any of its classes. */
public interface VideoSockets {

    void save(CompoundTag tag);

    void load(CompoundTag tag);

    void loaded();

    /** The block entity goes; {@code broken} when the block itself does, not just its chunk. */
    void gone(boolean broken);

    void renamed();

    AABB around(AABB box);

    /** Draws the cables. {@code buffers} is a MultiBufferSource, which a server does not have. */
    void draw(PoseStack pose, Object buffers);
}
