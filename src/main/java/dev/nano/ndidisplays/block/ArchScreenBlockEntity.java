package dev.nano.ndidisplays.block;

import dev.nano.ndidisplays.NdiDisplays;
import dev.nano.ndidisplays.compat.concertstage.CscRoofs;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import javax.annotation.Nullable;

/**
 * Arched LED screen: one mount block whose renderer draws a flat screen that bends upwards in the
 * middle, like the front of an arched stage roof. See {@link ArchShape} for the outline.
 *
 * The three offsets go from the middle of the mount to the middle of the line through the feet of
 * the arch: to the viewer's right, up, and forward along FACING to the back of the screen.
 */
public class ArchScreenBlockEntity extends BlockEntity implements DmxScreen {

    public static final int MAX_SOURCE_NAME = LedPanelBlockEntity.MAX_SOURCE_NAME;
    public static final int PATTERN_COUNT = LedPanelBlockEntity.PATTERN_COUNT;

    public static final float MIN_SPAN = 1.0F;
    public static final float MAX_SPAN = 128.0F;
    public static final float MIN_RISE = 0.1F;
    /** The arch is a half circle at most, see {@link ArchShape}. */
    public static final float MAX_RISE = MAX_SPAN / 2;
    public static final float MIN_HEIGHT = 0.25F;
    public static final float MAX_HEIGHT = 16.0F;
    /** How far the arch may be moved from the mount, metres, either way. */
    public static final float MAX_OFFSET = 128.0F;

    private static final int DEFAULT_PX_PER_BLOCK = 128;
    private static final float DEFAULT_BRIGHTNESS = 0.85F;
    private static final float DEFAULT_GAMMA = 2.2F;
    private static final int DEFAULT_PATTERN = 1;
    private static final float DEFAULT_SPAN = 8.0F;
    private static final float DEFAULT_RISE = 2.0F;
    private static final float DEFAULT_HEIGHT = 1.0F;

    private String sourceName = "";
    private int pixelsPerBlock = DEFAULT_PX_PER_BLOCK;
    private float brightness = DEFAULT_BRIGHTNESS;
    private float gamma = DEFAULT_GAMMA;
    private int testPattern = DEFAULT_PATTERN;
    private float span = DEFAULT_SPAN;
    private float rise = DEFAULT_RISE;
    private float bandHeight = DEFAULT_HEIGHT;
    /** false = a band along the arch, true = down to a level bottom edge. */
    private boolean filled;
    private float sideOffset;
    private float upOffset;
    private float outOffset;

    private final ScreenDmxState dmx = new ScreenDmxState();
    /** Input window: the region of the source frame this screen displays. */
    private final CropWindow crop = new CropWindow();

    public ArchScreenBlockEntity(BlockPos pos, BlockState state) {
        super(NdiDisplays.ARCH_SCREEN_BE.get(), pos, state);
    }

    public CropWindow crop() {
        return crop;
    }

    public String getSourceName() {
        return sourceName;
    }

    public int getPixelsPerBlock() {
        return pixelsPerBlock;
    }

    public float getBrightness() {
        return brightness;
    }

    /** Brightness with the DMX dimmer applied. */
    public float getEffectiveBrightness() {
        return brightness * dmx.dimmerFactor();
    }

    public float getGamma() {
        return gamma;
    }

    public int getTestPattern() {
        return testPattern;
    }

    public float getSpan() {
        return span;
    }

    public float getRise() {
        return rise;
    }

    public float getBandHeight() {
        return bandHeight;
    }

    public boolean isFilled() {
        return filled;
    }

    public ArchShape getShape() {
        return new ArchShape(span, rise, bandHeight, filled);
    }

    public float getSideOffset() {
        return sideOffset;
    }

    public float getUpOffset() {
        return upOffset;
    }

    public float getOutOffset() {
        return outOffset;
    }

    public Direction getFacing() {
        return getBlockState().getValue(ArchScreenBlock.FACING);
    }

    /** Whether the mount hub is hidden (blockstate-driven, so the model swaps with it). */
    public boolean isMountHidden() {
        return getBlockState().getValue(ArchScreenBlock.HIDDEN);
    }

    public void applyConfig(String source, int pxPerBlock, float brightness, int pattern,
                            float span, float rise, float bandHeight, boolean filled,
                            float sideOffset, float upOffset, float outOffset) {
        this.sourceName = Clamps.name(source, MAX_SOURCE_NAME);
        this.pixelsPerBlock = Clamps.i(pxPerBlock, 8, 1024);
        this.brightness = Clamps.f(brightness, 0.02F, 1.0F, DEFAULT_BRIGHTNESS);
        this.testPattern = Clamps.i(pattern, 0, PATTERN_COUNT - 1);
        shape(span, rise, bandHeight, filled, sideOffset, upOffset, outOffset);
        setChanged();
    }

    /** Takes the size and place of a roof's arch; the caller turns the block to its facing. */
    public void applyFit(CscRoofs.Fit fit) {
        shape(fit.span(), fit.rise(), fit.height(), filled, fit.side(), fit.up(), fit.out());
        setChanged();
    }

    private void shape(float span, float rise, float bandHeight, boolean filled,
                       float sideOffset, float upOffset, float outOffset) {
        this.span = Clamps.f(span, MIN_SPAN, MAX_SPAN, DEFAULT_SPAN);
        this.rise = Clamps.f(rise, MIN_RISE, MAX_RISE, DEFAULT_RISE);
        this.bandHeight = Clamps.f(bandHeight, MIN_HEIGHT, MAX_HEIGHT, DEFAULT_HEIGHT);
        this.filled = filled;
        this.sideOffset = Clamps.f(sideOffset, -MAX_OFFSET, MAX_OFFSET, 0);
        this.upOffset = Clamps.f(upOffset, -MAX_OFFSET, MAX_OFFSET, 0);
        this.outOffset = Clamps.f(outOffset, -MAX_OFFSET, MAX_OFFSET, 0);
    }

    /** NDI configuration card: switch to live video with the card's source. */
    public void applyNdiCard(String source) {
        this.sourceName = Clamps.name(source, MAX_SOURCE_NAME);
        this.testPattern = 0;
        setChanged();
    }

    // ------------------------------------------------------------------ DMX (Theatrical)

    @Override
    public ScreenDmxState dmx() {
        return dmx;
    }

    @Override
    public String getDmxModelName() {
        return "NDI Arched Screen";
    }

    @Override
    public String getDmxTranslationKey() {
        return getBlockState().getBlock().getDescriptionId();
    }

    @Override
    public void applyDmxFrame(int dimmer, int sourceByte) {
        if (level == null || level.isClientSide) {
            return;
        }
        boolean changed = dmx.setDimmer(dimmer);
        String slot = dmx.slotForByte(sourceByte);
        if (slot != null && (!slot.equals(sourceName) || testPattern != 0)) {
            sourceName = slot;
            testPattern = 0;
            changed = true;
        }
        if (changed) {
            setChanged();
            BlockState state = getBlockState();
            level.sendBlockUpdated(worldPosition, state, state, 3);
        }
    }

    @Override
    public void setLevel(net.minecraft.world.level.Level level) {
        super.setLevel(level);
        if (level != null && !level.isClientSide) {
            dev.nano.ndidisplays.compat.theatrical.TheatricalCompat.registerScreen(this);
        }
    }

    @Override
    public void setRemoved() {
        if (level != null && !level.isClientSide) {
            dev.nano.ndidisplays.compat.theatrical.TheatricalCompat.unregisterScreen(this);
        }
        super.setRemoved();
    }

    @Override
    public void onChunkUnloaded() {
        super.onChunkUnloaded();
        // Server chunk unload never calls setRemoved, so without this the DMX consumer — which
        // holds this block entity — stayed registered in Theatrical's network for the whole
        // session, and DMX arriving for the unloaded screen force-loaded the chunk on every
        // frame the desk sent. A reload re-registers through setLevel.
        if (level != null && !level.isClientSide) {
            dev.nano.ndidisplays.compat.theatrical.TheatricalCompat.unregisterScreen(this);
        }
    }

    @Override
    protected void saveAdditional(CompoundTag tag) {
        super.saveAdditional(tag);
        tag.putString("Source", sourceName);
        tag.putInt("PxPerBlock", pixelsPerBlock);
        tag.putFloat("Brightness", brightness);
        tag.putFloat("Gamma", gamma);
        tag.putInt("Pattern", testPattern);
        tag.putFloat("Span", span);
        tag.putFloat("Rise", rise);
        tag.putFloat("BandHeight", bandHeight);
        tag.putBoolean("Filled", filled);
        tag.putFloat("SideOffset", sideOffset);
        tag.putFloat("UpOffset", upOffset);
        tag.putFloat("OutOffset", outOffset);
        crop.save(tag);
        dmx.save(tag);
    }

    @Override
    public void load(CompoundTag tag) {
        super.load(tag);
        sourceName = Clamps.name(tag.getString("Source"), MAX_SOURCE_NAME);
        pixelsPerBlock = Clamps.i(tag.contains("PxPerBlock") ? tag.getInt("PxPerBlock") : DEFAULT_PX_PER_BLOCK,
                8, 1024);
        brightness = Clamps.f(tag.contains("Brightness") ? tag.getFloat("Brightness") : DEFAULT_BRIGHTNESS,
                0.02F, 1.0F, DEFAULT_BRIGHTNESS);
        gamma = Clamps.f(tag.contains("Gamma") ? tag.getFloat("Gamma") : DEFAULT_GAMMA, 1.0F, 3.0F, DEFAULT_GAMMA);
        testPattern = Clamps.i(tag.contains("Pattern") ? tag.getInt("Pattern") : DEFAULT_PATTERN,
                0, PATTERN_COUNT - 1);
        shape(tag.contains("Span") ? tag.getFloat("Span") : DEFAULT_SPAN,
                tag.contains("Rise") ? tag.getFloat("Rise") : DEFAULT_RISE,
                tag.contains("BandHeight") ? tag.getFloat("BandHeight") : DEFAULT_HEIGHT,
                tag.getBoolean("Filled"), tag.getFloat("SideOffset"), tag.getFloat("UpOffset"),
                tag.getFloat("OutOffset"));
        crop.load(tag);
        dmx.load(tag);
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

    @Override
    public AABB getRenderBoundingBox() {
        ArchShape shape = getShape();
        Vec3 middle = Vec3.atCenterOf(worldPosition)
                .add(Vec3.atLowerCornerOf(getFacing().getCounterClockWise().getNormal()).scale(sideOffset))
                .add(Vec3.atLowerCornerOf(getFacing().getNormal()).scale(outOffset))
                .add(0, upOffset + shape.rise() / 2, 0);
        double wide = shape.span() / 2 + shape.height() / 2 + 1;
        return AABB.ofSize(middle, 0, 0, 0)
                .inflate(wide, (shape.rise() + shape.height()) / 2 + 1, wide);
    }
}
