package dev.nano.ndidisplays.block;

import dev.nano.ndidisplays.NdiDisplays;
import dev.nano.ndidisplays.compat.rackworks.Jack;
import dev.nano.ndidisplays.compat.rackworks.VideoBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.world.level.block.state.BlockState;

import javax.annotation.Nullable;

import java.util.List;

/**
 * A production monitor: a desk display that shows one NDI source on its panel — the multiview's
 * single-feed sibling, for director's desks, green rooms and gallery walls. Pure receiver: it
 * holds a source name and a brightness, nothing else.
 */
public class ProMonitorBlockEntity extends VideoBlockEntity {

    public static final int MAX_SOURCE = 128;

    private String sourceName = "";
    private float brightness = 1.0F;
    private Fit fit = Fit.FILL;

    /** What an ultrawide does with a picture that is not 32:9. */
    public enum Fit {
        /** Edge to edge, cutting off what sticks out. */
        FILL,
        /** Edge to edge, pulled out of shape. */
        STRETCH,
        /** All of it, with dark bars. */
        WHOLE;

        public static Fit byOrdinal(int ordinal) {
            return values()[Clamps.i(ordinal, 0, values().length - 1)];
        }
    }

    public ProMonitorBlockEntity(BlockPos pos, BlockState state) {
        super(NdiDisplays.PRO_MONITOR_BE.get(), pos, state, 1);
    }

    public String getSourceName() {
        return sourceName;
    }

    public float getBrightness() {
        return brightness;
    }

    public Fit getFit() {
        return fit;
    }

    public boolean isUltrawide() {
        return getBlockState().getBlock() instanceof UltrawideMonitorBlock;
    }

    public boolean isWedge() {
        return getBlockState().getBlock() instanceof WedgeMonitorBlock;
    }

    public Direction getFacing() {
        return getBlockState().getValue(ProMonitorBlock.FACING);
    }

    /** Hung upside down by its foot (see {@link ProMonitorBlock#INVERTED}). */
    public boolean isInverted() {
        BlockState state = getBlockState();
        return !isWedge() && state.hasProperty(ProMonitorBlock.INVERTED) && state.getValue(ProMonitorBlock.INVERTED);
    }

    public void applyConfig(String source, float brightness, Fit fit) {
        this.fit = fit;
        this.sourceName = Clamps.name(source, MAX_SOURCE);
        this.brightness = Clamps.f(brightness, 0.1F, 1.0F, 1.0F);
        setChanged();
    }

    /** NDI configuration card: switch the panel to the card's source. */
    public void applyNdiCard(String source) {
        this.sourceName = Clamps.name(source, MAX_SOURCE);
        setChanged();
    }

    /** The ultrawide's picture reaches a block to either side of its middle. */
    @Override
    public net.minecraft.world.phys.AABB getRenderBoundingBox() {
        net.minecraft.world.phys.AABB box = new net.minecraft.world.phys.AABB(worldPosition);
        return withCables(isUltrawide() ? box.inflate(1.0, 0.0, 1.0) : box);
    }

    // ------------------------------------------------------------------ SDI socket (RackWorks' cables)

    private static final List<Jack> ULTRAWIDE_JACKS = List.of(Jack.in(1, 6.6, 8.6, 13.35, 0.1));
    private static final List<Jack> WEDGE_JACKS = List.of(new Jack(false, 1, 0.3125, 0.1375, 0.135, 0.02, false));
    private static final List<Jack> JACKS = List.of(new Jack(false, 1, 0.33, 0.22, 0.485, 0.02, false));
    /** The same socket with the monitor hung by its foot. */
    private static final List<Jack> HUNG_JACKS = List.of(new Jack(false, 1, 0.67, 0.78, 0.485, 0.02, false));

    @Override
    public List<Jack> jacks() {
        return isUltrawide() ? ULTRAWIDE_JACKS : isWedge() ? WEDGE_JACKS : isInverted() ? HUNG_JACKS : JACKS;
    }

    @Override
    public Direction jackFacing() {
        return getFacing();
    }

    @Override
    protected void videoIn(int input, String name, String before) {
        if (!name.isEmpty() || sourceName.equals(before)) {
            applyNdiCard(name);
        }
    }

    @Override
    protected void saveAdditional(CompoundTag tag) {
        super.saveAdditional(tag);
        tag.putString("Source", sourceName);
        tag.putFloat("Brightness", brightness);
        tag.putInt("Fit", fit.ordinal());
    }

    @Override
    public void load(CompoundTag tag) {
        super.load(tag);
        sourceName = Clamps.name(tag.getString("Source"), MAX_SOURCE);
        fit = Fit.byOrdinal(tag.getInt("Fit"));
        brightness = Clamps.f(tag.contains("Brightness") ? tag.getFloat("Brightness") : 1.0F,
                0.1F, 1.0F, 1.0F);
    }

    @Override
    public CompoundTag getUpdateTag() {
        return saveWithoutMetadata();
    }

    @Override
    @Nullable
    public ClientboundBlockEntityDataPacket getUpdatePacket() {
        return ClientboundBlockEntityDataPacket.create(this);
    }

    @Override
    public void onDataPacket(Connection net, ClientboundBlockEntityDataPacket packet) {
        if (packet.getTag() != null) {
            load(packet.getTag());
        }
    }
}
