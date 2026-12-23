package dev.nano.ndidisplays.block;

import dev.nano.ndidisplays.NdiDisplays;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * A motorised drop-down projection screen: a case with a roller in it, and the cloth hanging out.
 *
 * <p>Nothing counts the cloth out tick by tick. The screen keeps how much was out when the motor was
 * last switched, when that was and which way it turns; where the cloth is now follows from the game
 * time, on the server and on every client alike. A chunk that was unloaded during the run finds its
 * screen at the limit.
 */
public class ProjectionScreenBlockEntity extends BlockEntity {

    /** What the three keys of the remote, the wall switch and the menu send. */
    public enum Motor {
        STOP(0), DOWN(1), UP(-1);

        private final int way;

        Motor(int way) {
            this.way = way;
        }

        public static Motor byId(int id) {
            return values()[Mth.clamp(id, 0, 2)];
        }
    }

    public static final float MIN_WIDTH = 1.0F;
    public static final float MAX_WIDTH = 24.0F;
    public static final float MIN_ASPECT = 0.5F;
    public static final float MAX_ASPECT = 4.0F;
    public static final float MAX_DROP = 16.0F;
    public static final float MIN_SPEED = 0.05F;
    public static final float MAX_SPEED = 2.0F;

    /** The black masking round the white, in blocks. */
    public static final float BORDER = 0.06F;
    /** Where the cloth leaves the case, above the floor of the block. */
    public static final float SLOT_Y = 0.72F;
    /** Cloth in front of the case's middle, and the case's middle behind the block's when on a wall. */
    private static final float CLOTH_Z = 0.045F;
    private static final float WALL_Z = -0.36F;

    /** Screens this client has loaded, for the projectors to look for. */
    private static final Set<ProjectionScreenBlockEntity> ON_CLIENT = ConcurrentHashMap.newKeySet();

    private float width = 4.0F;
    private float aspect = 16.0F / 9.0F;
    private float drop = 0.3F;
    private float speed = 0.25F;

    private Motor motor = Motor.STOP;
    private float outThen;
    private long switchedAt;
    private boolean powered;

    private float shown = -1.0F;
    private long shownAt;

    public ProjectionScreenBlockEntity(BlockPos pos, BlockState state) {
        super(NdiDisplays.PROJECTION_SCREEN_BE.get(), pos, state);
    }

    // ------------------------------------------------------------------ the motor

    /** Cloth between the case and the bottom bar with the screen all the way down. */
    public float travel() {
        return drop + pictureHeight() + 2.0F * BORDER;
    }

    /** Cloth that is out, in blocks. */
    public float out(float partialTick) {
        float run = motor.way == 0 || level == null ? 0.0F
                : (float) Math.max(0.0, (level.getGameTime() - switchedAt + partialTick) * speed / 20.0);
        return Mth.clamp(outThen + motor.way * run, 0.0F, travel());
    }

    public boolean isMoving() {
        float out = out(0.0F);
        return motor == Motor.DOWN ? out < travel() : motor == Motor.UP && out > 0.0F;
    }

    public boolean isUp() {
        return out(0.0F) <= 0.0F;
    }

    public boolean isDown() {
        return out(0.0F) >= travel();
    }

    public Motor motor() {
        return motor;
    }

    public void run(Motor way) {
        if (level == null || way == motor && way != Motor.STOP && isMoving()) {
            return;
        }
        boolean moved = isMoving();
        settle();
        motor = way;
        if (moved || isMoving()) {
            level.playSound(null, worldPosition, SoundEvents.LEVER_CLICK, SoundSource.BLOCKS, 0.35F, 0.7F);
        }
        sync();
    }

    /** A wall switch on the case's trigger input: the screen follows it when it is thrown. */
    void redstone(boolean on) {
        if (on != powered) {
            powered = on;
            run(on ? Motor.DOWN : Motor.UP);
        }
    }

    /** From here on the run is counted from now. */
    private void settle() {
        outThen = out(0.0F);
        switchedAt = level == null ? 0L : level.getGameTime();
    }

    public void configure(float width, float aspect, float drop, float speed) {
        settle();
        this.width = Clamps.f(width, MIN_WIDTH, MAX_WIDTH, this.width);
        this.aspect = Clamps.f(aspect, MIN_ASPECT, MAX_ASPECT, this.aspect);
        this.drop = Clamps.f(drop, 0.0F, MAX_DROP, this.drop);
        this.speed = Clamps.f(speed, MIN_SPEED, MAX_SPEED, this.speed);
        sync();
    }

    private void sync() {
        setChanged();
        if (level != null && !level.isClientSide) {
            level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), 2);
        }
    }

    /**
     * The cloth as it is drawn. The client's clock is put right once a second, which would show as a
     * twitch, so the picture glides after the reckoning instead.
     */
    public float shownOut() {
        float now = out(Mth.clamp(partial, 0.0F, 1.0F));
        long at = System.nanoTime();
        double dt = Math.min(0.25, (at - shownAt) / 1.0E9);
        shownAt = at;
        if (shown < 0.0F || Math.abs(now - shown) > 0.75F) {
            shown = now;
        } else {
            shown += (float) ((now - shown) * (1.0 - Math.exp(-dt * 12.0)));
            if (Math.abs(now - shown) < 5.0E-4F) {
                shown = now;
            }
        }
        return Math.min(shown, travel());
    }

    private static float partial;

    /** Client: how far into the tick the frame being drawn is. */
    public static void frame(float partialTick) {
        partial = partialTick;
    }

    // ------------------------------------------------------------------ where things are

    public float pictureWidth() {
        return width;
    }

    public float pictureHeight() {
        return width / aspect;
    }

    public float aspect() {
        return aspect;
    }

    public float drop() {
        return drop;
    }

    public float speed() {
        return speed;
    }

    /** The way the white side looks. */
    public Direction facing() {
        BlockState state = getBlockState();
        return state.hasProperty(ProjectionScreenBlock.FACING) ? state.getValue(ProjectionScreenBlock.FACING) : Direction.NORTH;
    }

    public boolean onWall() {
        BlockState state = getBlockState();
        return state.hasProperty(ProjectionScreenBlock.HANGING) && !state.getValue(ProjectionScreenBlock.HANGING);
    }

    /** The case's middle, along the way the screen looks, from the middle of the block. */
    public float caseZ() {
        return onWall() ? WALL_Z : 0.0F;
    }

    /** The front of the cloth, measured the same way. */
    public float clothZ() {
        return caseZ() + CLOTH_Z;
    }

    /** From across, up, and out of the screen's front, about the middle of the block's floor. */
    public Vec3 world(double x, double y, double z) {
        Direction f = facing();
        // up x front
        return new Vec3(worldPosition.getX() + 0.5 + f.getStepZ() * x + f.getStepX() * z,
                worldPosition.getY() + y,
                worldPosition.getZ() + 0.5 - f.getStepX() * x + f.getStepZ() * z);
    }

    /** Corners of the white that is out, from lower left seen from the front; null while none is. */
    @javax.annotation.Nullable
    public Vec3[] whiteCorners(float out, double lift) {
        float low = SLOT_Y - out + BORDER;
        float high = Math.min(low + pictureHeight(), SLOT_Y);
        if (high - low < 0.01F) {
            return null;
        }
        double half = width / 2.0;
        double z = clothZ() + lift;
        return new Vec3[]{world(-half, low, z), world(half, low, z), world(half, high, z), world(-half, high, z)};
    }

    public static Iterable<ProjectionScreenBlockEntity> inClientLevel(Level level) {
        ON_CLIENT.removeIf(screen -> screen.isRemoved() || screen.getLevel() != level);
        return ON_CLIENT;
    }

    @Override
    public void onLoad() {
        super.onLoad();
        if (level != null && level.isClientSide) {
            ON_CLIENT.add(this);
        }
    }

    @Override
    public void setRemoved() {
        super.setRemoved();
        ON_CLIENT.remove(this);
    }

    @Override
    public void clearRemoved() {
        super.clearRemoved();
        if (level != null && level.isClientSide) {
            ON_CLIENT.add(this);
        }
    }

    // ------------------------------------------------------------------ data

    @Override
    protected void saveAdditional(CompoundTag tag) {
        super.saveAdditional(tag);
        tag.putFloat("Width", width);
        tag.putFloat("Aspect", aspect);
        tag.putFloat("Drop", drop);
        tag.putFloat("Speed", speed);
        tag.putByte("Motor", (byte) motor.ordinal());
        tag.putFloat("Out", outThen);
        tag.putLong("Since", switchedAt);
        tag.putBoolean("Powered", powered);
    }

    @Override
    public void load(CompoundTag tag) {
        super.load(tag);
        if (!tag.contains("Width")) {
            return;
        }
        width = Clamps.f(tag.getFloat("Width"), MIN_WIDTH, MAX_WIDTH, 4.0F);
        aspect = Clamps.f(tag.getFloat("Aspect"), MIN_ASPECT, MAX_ASPECT, 16.0F / 9.0F);
        drop = Clamps.f(tag.getFloat("Drop"), 0.0F, MAX_DROP, 0.3F);
        speed = Clamps.f(tag.getFloat("Speed"), MIN_SPEED, MAX_SPEED, 0.25F);
        motor = Motor.byId(tag.getByte("Motor"));
        outThen = Clamps.f(tag.getFloat("Out"), 0.0F, travel(), 0.0F);
        switchedAt = tag.getLong("Since");
        powered = tag.getBoolean("Powered");
    }

    @Override
    public CompoundTag getUpdateTag() {
        return saveWithoutMetadata();
    }

    @Override
    public ClientboundBlockEntityDataPacket getUpdatePacket() {
        return ClientboundBlockEntityDataPacket.create(this);
    }

    @Override
    public void onDataPacket(Connection net, ClientboundBlockEntityDataPacket pkt) {
        if (pkt.getTag() != null) {
            load(pkt.getTag());
        }
    }

    @Override
    public AABB getRenderBoundingBox() {
        double half = width / 2.0 + 0.4;
        return new AABB(world(-half, 1.0, -0.5), world(half, SLOT_Y - travel() - 0.2, 0.5));
    }
}
