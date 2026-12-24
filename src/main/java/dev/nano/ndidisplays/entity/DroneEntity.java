package dev.nano.ndidisplays.entity;

import dev.nano.ndidisplays.NdiDisplays;
import dev.nano.ndidisplays.block.Clamps;
import dev.nano.ndidisplays.block.NdiCameraBlockEntity;
import dev.nano.ndidisplays.client.DroneFlightControl;
import dev.nano.ndidisplays.item.DroneRemoteItem;
import dev.nano.ndidisplays.path.DronePath;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;

import javax.annotation.Nullable;
import java.util.Optional;
import java.util.UUID;

/**
 * Persistent NDI drone. Placed from an item, linked to a remote, flown remotely via FPV.
 * The lens {@link NdiCameraBlockEntity.ViewState} is the same pose the FPV camera uses.
 */
public class DroneEntity extends Entity {

    public static final int MAX_SOURCE_NAME = 128;
    public static final float MIN_PITCH = -45.0F;
    public static final float MAX_PITCH = 85.0F;
    public static final float DEFAULT_MAX_SPEED = 8.0F;
    public static final double LENS_FORWARD = 0.28;
    public static final double LENS_UP = 0.10;

    private static final EntityDataAccessor<Float> HEADING =
            SynchedEntityData.defineId(DroneEntity.class, EntityDataSerializers.FLOAT);
    private static final EntityDataAccessor<Float> GIMBAL_PITCH =
            SynchedEntityData.defineId(DroneEntity.class, EntityDataSerializers.FLOAT);
    private static final EntityDataAccessor<Boolean> FLYING =
            SynchedEntityData.defineId(DroneEntity.class, EntityDataSerializers.BOOLEAN);
    private static final EntityDataAccessor<Boolean> LIVE =
            SynchedEntityData.defineId(DroneEntity.class, EntityDataSerializers.BOOLEAN);
    private static final EntityDataAccessor<String> SOURCE_NAME =
            SynchedEntityData.defineId(DroneEntity.class, EntityDataSerializers.STRING);
    private static final EntityDataAccessor<Integer> RESOLUTION =
            SynchedEntityData.defineId(DroneEntity.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Integer> FPS =
            SynchedEntityData.defineId(DroneEntity.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Float> FOV =
            SynchedEntityData.defineId(DroneEntity.class, EntityDataSerializers.FLOAT);
    private static final EntityDataAccessor<Float> MAX_SPEED =
            SynchedEntityData.defineId(DroneEntity.class, EntityDataSerializers.FLOAT);
    private static final EntityDataAccessor<CompoundTag> PATH_TAG =
            SynchedEntityData.defineId(DroneEntity.class, EntityDataSerializers.COMPOUND_TAG);
    private static final EntityDataAccessor<Boolean> PATH_PLAYING =
            SynchedEntityData.defineId(DroneEntity.class, EntityDataSerializers.BOOLEAN);
    private static final EntityDataAccessor<Float> BODY_PITCH =
            SynchedEntityData.defineId(DroneEntity.class, EntityDataSerializers.FLOAT);
    private static final EntityDataAccessor<Float> BODY_ROLL =
            SynchedEntityData.defineId(DroneEntity.class, EntityDataSerializers.FLOAT);
    private static final EntityDataAccessor<Float> ROTOR_RPM =
            SynchedEntityData.defineId(DroneEntity.class, EntityDataSerializers.FLOAT);
    private static final EntityDataAccessor<Integer> FLIGHT_STATE =
            SynchedEntityData.defineId(DroneEntity.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Float> HOME_DIST =
            SynchedEntityData.defineId(DroneEntity.class, EntityDataSerializers.FLOAT);
    private static final EntityDataAccessor<Optional<UUID>> PILOT_ID =
            SynchedEntityData.defineId(DroneEntity.class, EntityDataSerializers.OPTIONAL_UUID);

    private final DronePath path = new DronePath();
    private CompoundTag lastClientPath = new CompoundTag();
    private float prevHeading;
    private float prevPitch;
    private float prevBodyPitch;
    private float prevBodyRoll;
    private float prevRotorRpm;
    private Vec3 velocity = Vec3.ZERO;
    @Nullable
    private Vec3 homePos;
    private DronePhysics.RthPhase rthPhase = DronePhysics.RthPhase.NONE;
    private int blockedClimbTicks;
    private boolean hasPilotInput;
    private int inputGrace;
    private float inputForward;
    private float inputStrafe;
    private float inputVertical;
    private float inputYaw;
    private float inputPitch;
    private int inputFlightMode = DroneFlightControl.FlightMode.NORMAL.id();
    private boolean inputBrake;

    public DroneEntity(EntityType<?> type, Level level) {
        super(type, level);
        this.blocksBuilding = false;
        this.noPhysics = false;
        this.setNoGravity(true);
    }

    public static DroneEntity create(Level level, Vec3 pos, float yaw) {
        DroneEntity drone = new DroneEntity(NdiDisplays.DRONE.get(), level);
        drone.moveTo(pos.x, pos.y, pos.z, yaw, 0.0F);
        drone.entityData.set(HEADING, yaw);
        drone.entityData.set(SOURCE_NAME, defaultSourceName(drone.getUUID()));
        return drone;
    }

    public static String defaultSourceName(UUID id) {
        String shortId = id.toString().substring(0, 8);
        return "MC Drone " + shortId;
    }

    @Override
    protected void defineSynchedData() {
        entityData.define(HEADING, 0.0F);
        entityData.define(GIMBAL_PITCH, 0.0F);
        entityData.define(FLYING, false);
        entityData.define(LIVE, true);
        entityData.define(SOURCE_NAME, "MC Drone");
        entityData.define(RESOLUTION, 1);
        entityData.define(FPS, 30);
        entityData.define(FOV, 70.0F);
        entityData.define(MAX_SPEED, DEFAULT_MAX_SPEED);
        entityData.define(PATH_TAG, new CompoundTag());
        entityData.define(PATH_PLAYING, false);
        entityData.define(BODY_PITCH, 0.0F);
        entityData.define(BODY_ROLL, 0.0F);
        entityData.define(ROTOR_RPM, 0.0F);
        entityData.define(FLIGHT_STATE, DronePhysics.FlightState.LANDED.ordinal());
        entityData.define(HOME_DIST, 0.0F);
        entityData.define(PILOT_ID, Optional.empty());
    }

    @Override
    public void onSyncedDataUpdated(EntityDataAccessor<?> key) {
        super.onSyncedDataUpdated(key);
        if (level().isClientSide && PILOT_ID.equals(key)) {
            DistExecutor.unsafeRunWhenOn(Dist.CLIENT,
                    () -> () -> dev.nano.ndidisplays.client.DronePilotMode.onPilotSynced(this));
        }
    }

    @Nullable
    public UUID pilotId() {
        return entityData.get(PILOT_ID).orElse(null);
    }

    public boolean isPiloted() {
        return entityData.get(PILOT_ID).isPresent();
    }

    public boolean isPilotedBy(@Nullable Player player) {
        if (player == null) {
            return false;
        }
        UUID id = pilotId();
        return id != null && id.equals(player.getUUID());
    }

    @Override
    public void onAddedToWorld() {
        super.onAddedToWorld();
        if (level().isClientSide) {
            dev.nano.ndidisplays.client.CameraFeedManager.registerDrone(this);
        }
    }

    @Override
    public void onRemovedFromWorld() {
        if (level().isClientSide) {
            dev.nano.ndidisplays.client.CameraFeedManager.unregisterDrone(this);
        }
        super.onRemovedFromWorld();
    }

    public float heading() {
        return entityData.get(HEADING);
    }

    public float gimbalPitch() {
        return entityData.get(GIMBAL_PITCH);
    }

    public float heading(float partialTick) {
        return Mth.rotLerp(partialTick, prevHeading, heading());
    }

    public float gimbalPitch(float partialTick) {
        return Mth.lerp(partialTick, prevPitch, gimbalPitch());
    }

    public float bodyPitch() {
        return entityData.get(BODY_PITCH);
    }

    public float bodyRoll() {
        return entityData.get(BODY_ROLL);
    }

    public float bodyPitch(float partialTick) {
        return Mth.lerp(partialTick, prevBodyPitch, bodyPitch());
    }

    public float bodyRoll(float partialTick) {
        return Mth.lerp(partialTick, prevBodyRoll, bodyRoll());
    }

    public float rotorRpm() {
        return entityData.get(ROTOR_RPM);
    }

    public float rotorRpm(float partialTick) {
        return Mth.lerp(partialTick, prevRotorRpm, rotorRpm());
    }

    public DronePhysics.FlightState flightState() {
        return DronePhysics.FlightState.byOrdinal(entityData.get(FLIGHT_STATE));
    }

    public boolean isRthActive() {
        return flightState() == DronePhysics.FlightState.RTH || rthPhase != DronePhysics.RthPhase.NONE;
    }

    public float homeDistance() {
        return entityData.get(HOME_DIST);
    }

    public double speedMetersPerSec() {
        return velocity.length();
    }

    public double horizontalSpeed() {
        return Math.hypot(velocity.x, velocity.z);
    }

    public double verticalSpeed() {
        return velocity.y;
    }

    /** Height above the nearest solid block surface below the drone (up to 64 blocks). */
    public double altitudeAgl() {
        var pos = blockPosition();
        for (int dy = 0; dy <= 64; dy++) {
            var check = pos.below(dy);
            var shape = level().getBlockState(check).getCollisionShape(level(), check);
            if (!shape.isEmpty()) {
                double topY = check.getY() + shape.max(net.minecraft.core.Direction.Axis.Y);
                return Math.max(0.0, getY() - topY);
            }
        }
        return 64.0;
    }

    public boolean isFlying() {
        return entityData.get(FLYING);
    }

    public boolean isLive() {
        return entityData.get(LIVE);
    }

    public String getSourceName() {
        return entityData.get(SOURCE_NAME);
    }

    public String getEffectiveSourceName() {
        String name = getSourceName();
        return name == null || name.isBlank() ? defaultSourceName(getUUID()) : name;
    }

    public int getResolutionIndex() {
        return Clamps.i(entityData.get(RESOLUTION), 0, 2);
    }

    public int getWidth() {
        return NdiCameraBlockEntity.RES_W[getResolutionIndex()];
    }

    public int getHeight() {
        return NdiCameraBlockEntity.RES_H[getResolutionIndex()];
    }

    public int getFps() {
        return Clamps.i(entityData.get(FPS), 1, 60);
    }

    public float getFov() {
        return Clamps.f(entityData.get(FOV), 15.0F, 110.0F, 70.0F);
    }

    public float getMaxSpeed() {
        return Clamps.f(entityData.get(MAX_SPEED), 1.0F, 16.0F, DEFAULT_MAX_SPEED);
    }

    public DronePath path() {
        if (level().isClientSide) {
            CompoundTag tag = entityData.get(PATH_TAG);
            if (!tag.equals(lastClientPath)) {
                lastClientPath = tag.copy();
                path.load(tag);
            }
            if (entityData.get(PATH_PLAYING)) {
                if (!path.isPlaying() && path.size() >= 2) {
                    path.play();
                }
            } else if (path.isPlaying()) {
                path.stop();
            }
        }
        return path;
    }

    public void setGimbal(float heading, float pitch) {
        entityData.set(HEADING, Float.isFinite(heading) ? Mth.wrapDegrees(heading) : 0.0F);
        entityData.set(GIMBAL_PITCH, Clamps.f(pitch, MIN_PITCH, MAX_PITCH, 0.0F));
    }

    public NdiCameraBlockEntity.ViewState viewState(float partialTick) {
        float yaw = heading(partialTick);
        float pitch = gimbalPitch(partialTick);
        Vec3 pos = position().add(0.0, LENS_UP, 0.0);
        if (partialTick != 1.0F) {
            pos = new Vec3(
                    Mth.lerp(partialTick, xo, getX()),
                    Mth.lerp(partialTick, yo, getY()) + LENS_UP,
                    Mth.lerp(partialTick, zo, getZ()));
        }
        Vec3 forward = Vec3.directionFromRotation(pitch, yaw);
        return new NdiCameraBlockEntity.ViewState(pos.add(forward.scale(LENS_FORWARD)), yaw, pitch);
    }

    public void applyPilotInput(float forward, float strafe, float vertical, float yaw, float pitch) {
        applyPilotInput(forward, strafe, vertical, yaw, pitch,
                DroneFlightControl.FlightMode.NORMAL.id(), false);
    }

    public void applyPilotInput(float forward, float strafe, float vertical, float yaw, float pitch,
                                int flightModeId, boolean brake) {
        this.hasPilotInput = true;
        this.inputGrace = 8;
        this.inputForward = Clamps.f(forward, -1.0F, 1.0F, 0.0F);
        this.inputStrafe = Clamps.f(strafe, -1.0F, 1.0F, 0.0F);
        this.inputVertical = Clamps.f(vertical, -1.0F, 1.0F, 0.0F);
        this.inputYaw = Float.isFinite(yaw) ? Mth.wrapDegrees(yaw) : 0.0F;
        this.inputPitch = Clamps.f(pitch, MIN_PITCH, MAX_PITCH, 0.0F);
        this.inputFlightMode = Clamps.i(flightModeId, 0, DroneFlightControl.FlightMode.values().length - 1);
        this.inputBrake = brake;
    }

    public boolean enterPilot(Player player) {
        if (isPiloted() || player.isRemoved()) {
            return false;
        }
        if (homePos == null) {
            homePos = position();
        }
        entityData.set(PILOT_ID, Optional.of(player.getUUID()));
        player.displayClientMessage(Component.translatable("gui.ndidisplays.drone.piloting"), true);
        return true;
    }

    public void toggleRth(@Nullable Player player) {
        if (level().isClientSide) {
            return;
        }
        if (rthPhase != DronePhysics.RthPhase.NONE) {
            rthPhase = DronePhysics.RthPhase.NONE;
            entityData.set(FLIGHT_STATE, isFlying()
                    ? DronePhysics.FlightState.HOVER.ordinal()
                    : DronePhysics.FlightState.LANDED.ordinal());
            if (player != null) {
                player.displayClientMessage(Component.translatable("gui.ndidisplays.drone.rth_cancelled"), true);
            }
            return;
        }
        if (homePos == null) {
            homePos = position();
        }
        if (path.isPlaying()) {
            path.stop();
            syncPath();
        }
        rthPhase = DronePhysics.RthPhase.CLIMB;
        blockedClimbTicks = 0;
        entityData.set(FLYING, true);
        entityData.set(FLIGHT_STATE, DronePhysics.FlightState.RTH.ordinal());
        if (player != null) {
            player.displayClientMessage(Component.translatable("gui.ndidisplays.drone.rth_engaged"), true);
        }
    }

    public void exitPilot(@Nullable Player player) {
        if (player != null && !isPilotedBy(player)) {
            return;
        }
        entityData.set(PILOT_ID, Optional.empty());
        hasPilotInput = false;
        inputGrace = 0;
        inputBrake = false;
        landIfNearGround();
    }

    public void applyConfig(String source, boolean live, int resolution, int fps, float fov, float maxSpeed) {
        entityData.set(SOURCE_NAME, Clamps.name(source, MAX_SOURCE_NAME));
        entityData.set(LIVE, live);
        entityData.set(RESOLUTION, Clamps.i(resolution, 0, NdiCameraBlockEntity.RES_W.length - 1));
        int snapped = fps <= 24 ? 24 : fps <= 30 ? 30 : 60;
        entityData.set(FPS, snapped);
        entityData.set(FOV, Clamps.f(fov, 15.0F, 110.0F, 70.0F));
        entityData.set(MAX_SPEED, Clamps.f(maxSpeed, 1.0F, 16.0F, DEFAULT_MAX_SPEED));
    }

    public void syncPath() {
        entityData.set(PATH_TAG, path.save());
        entityData.set(PATH_PLAYING, path.isPlaying());
    }

    public void addWaypointHere() {
        NdiCameraBlockEntity.ViewState view = viewState(1.0F);
        path.add(new DronePath.Waypoint(position(), view.yaw(), view.pitch(),
                Math.max(1.0F, getMaxSpeed() * 0.5F), 0));
        syncPath();
    }

    @Override
    public void tick() {
        super.tick();
        if (!level().isClientSide) {
            UUID pid = pilotId();
            if (pid != null) {
                Player pilot = level().getPlayerByUUID(pid);
                if (pilot == null || !pilot.isAlive() || pilot.isRemoved()) {
                    exitPilot(null);
                }
            }
        }
        if (path.isPlaying()) {
            if (level().isClientSide) {
                return;
            }
            DronePath.Sample sample = path.tick();
            if (sample != null) {
                entityData.set(FLYING, true);
                entityData.set(ROTOR_RPM, 0.85F);
                entityData.set(FLIGHT_STATE, DronePhysics.FlightState.PATH.ordinal());
                entityData.set(BODY_PITCH, 0.0F);
                entityData.set(BODY_ROLL, 0.0F);
                setGimbal(sample.yaw(), sample.pitch());
                setDeltaMovement(Vec3.ZERO);
                velocity = Vec3.ZERO;
                setPos(sample.pos().x, sample.pos().y, sample.pos().z);
                if (homePos != null) {
                    entityData.set(HOME_DIST, (float) position().distanceTo(homePos));
                }
                if (!entityData.get(PATH_PLAYING)) {
                    entityData.set(PATH_PLAYING, true);
                }
            } else if (!path.isPlaying()) {
                entityData.set(PATH_PLAYING, false);
                landIfNearGround();
            }
            return;
        }
        flyFromInput();
    }

    /**
     * Driven remotely by {@link DroneInputPacket} from the ground pilot holding the remote.
     */
    private void flyFromInput() {
        float forward = 0.0F;
        float strafe = 0.0F;
        float vertical = 0.0F;
        boolean piloted = isPiloted();
        if (piloted && (hasPilotInput || inputGrace > 0)) {
            forward = inputForward;
            strafe = inputStrafe;
            vertical = inputVertical;
            setGimbal(inputYaw, inputPitch);
        } else if (hasPilotInput || inputGrace > 0) {
            forward = inputForward;
            strafe = inputStrafe;
            vertical = inputVertical;
            setGimbal(inputYaw, inputPitch);
        }
        if (inputGrace > 0) {
            inputGrace--;
        }
        hasPilotInput = false;

        DroneFlightControl.FlightMode mode = DroneFlightControl.FlightMode.byId(inputFlightMode);
        if (!level().isClientSide && homePos == null && (isFlying() || piloted)) {
            homePos = position();
        }

        DronePhysics.StepResult res = DronePhysics.step(new DronePhysics.StepInput(
                position(), velocity, heading(), bodyPitch(), bodyRoll(), rotorRpm(),
                isFlying(), onGround(), piloted, inputBrake,
                forward, strafe, vertical, getMaxSpeed(), mode, homePos, rthPhase,
                blockedClimbTicks));

        rthPhase = res.rthPhase();
        velocity = res.velocity();

        if (res.hopTakeoff() && (onGround() || verticalCollision)) {
            setPos(getX(), getY() + 0.35, getZ());
        }
        if (res.rthHasHeading() && !level().isClientSide) {
            setGimbal(res.rthHeadingDeg(), gimbalPitch());
        }
        if (!level().isClientSide) {
            entityData.set(FLYING, res.flying());
            entityData.set(BODY_PITCH, res.bodyPitch());
            entityData.set(BODY_ROLL, res.bodyRoll());
            entityData.set(ROTOR_RPM, res.rotorRpm());
            entityData.set(FLIGHT_STATE, res.state().ordinal());
            entityData.set(HOME_DIST, homePos == null ? 0.0F : (float) position().distanceTo(homePos));
        }

        Vec3 prevPos = position();
        Vec3 stepMove = velocity.scale(1.0 / 20.0);
        move(MoverType.SELF, stepMove);
        Vec3 actualMove = position().subtract(prevPos);
        setDeltaMovement(velocity.scale(1.0 / 20.0));
        boolean climbBlocked = rthPhase == DronePhysics.RthPhase.CLIMB
                && stepMove.y > 1e-4 && actualMove.y < stepMove.y * 0.1;
        blockedClimbTicks = climbBlocked ? blockedClimbTicks + 1 : 0;
        if (horizontalCollision) {
            // Smooth wall-sliding: zero only the blocked axis instead of stalling diagonal motion.
            double vx = Math.abs(stepMove.x) > 1e-4 && Math.abs(actualMove.x) < Math.abs(stepMove.x) * 0.4
                    ? 0.0 : velocity.x;
            double vz = Math.abs(stepMove.z) > 1e-4 && Math.abs(actualMove.z) < Math.abs(stepMove.z) * 0.4
                    ? 0.0 : velocity.z;
            velocity = new Vec3(vx, velocity.y, vz);
        }
        if (verticalCollision && velocity.y < 0.0 && !(vertical > 0.05F)) {
            velocity = new Vec3(velocity.x, 0.0, velocity.z);
        }
    }

    @Nullable
    @Override
    public LivingEntity getControllingPassenger() {
        return null;
    }

    private void landIfNearGround() {
        if (level().isClientSide) {
            return;
        }
        BlockHit ground = findGround();
        if (ground != null && getY() - ground.y <= 0.4) {
            setPos(getX(), ground.y + 0.02, getZ());
            entityData.set(FLYING, false);
            velocity = Vec3.ZERO;
            setDeltaMovement(Vec3.ZERO);
        }
    }

    private record BlockHit(double y) {
    }

    @Nullable
    private BlockHit findGround() {
        var pos = blockPosition();
        for (int dy = 0; dy <= 8; dy++) {
            var check = pos.below(dy);
            if (!level().getBlockState(check).getCollisionShape(level(), check).isEmpty()) {
                return new BlockHit(check.getY() + 1.0);
            }
        }
        return null;
    }

    @Override
    public void baseTick() {
        if (level().isClientSide) {
            prevHeading = heading();
            prevPitch = gimbalPitch();
            prevBodyPitch = bodyPitch();
            prevBodyRoll = bodyRoll();
            prevRotorRpm = rotorRpm();
        }
        super.baseTick();
    }

    @Override
    public InteractionResult interact(Player player, InteractionHand hand) {
        ItemStack stack = player.getItemInHand(hand);
        if (stack.getItem() instanceof DroneRemoteItem) {
            if (!level().isClientSide) {
                DroneRemoteItem.link(stack, this);
                player.displayClientMessage(Component.translatable("gui.ndidisplays.drone.linked"), true);
                level().playSound(null, blockPosition(), SoundEvents.NOTE_BLOCK_CHIME.value(),
                        SoundSource.PLAYERS, 0.6F, 1.4F);
            }
            return InteractionResult.sidedSuccess(level().isClientSide);
        }
        if (player.isShiftKeyDown() && stack.isEmpty() && !isPiloted()) {
            if (!level().isClientSide) {
                pickup(player);
            }
            return InteractionResult.sidedSuccess(level().isClientSide);
        }
        return InteractionResult.PASS;
    }

    public void pickup(Player player) {
        if (isPiloted()) {
            return;
        }
        ItemStack stack = new ItemStack(NdiDisplays.DRONE_ITEM.get());
        if (!player.addItem(stack) && !player.getAbilities().instabuild) {
            player.drop(stack, false);
        }
        discard();
    }

    @Override
    public boolean isPickable() {
        return true;
    }

    @Override
    public boolean isPushable() {
        return false;
    }

    @Override
    public boolean isAttackable() {
        return false;
    }

    @Override
    public boolean hurt(DamageSource source, float amount) {
        return false;
    }

    @Override
    public boolean canBeCollidedWith() {
        return false;
    }

    @Override
    protected boolean canAddPassenger(Entity passenger) {
        return false;
    }

    @Override
    protected void readAdditionalSaveData(CompoundTag tag) {
        setGimbal(tag.getFloat("heading"), tag.getFloat("pitch"));
        entityData.set(FLYING, tag.getBoolean("flying"));
        entityData.set(LIVE, !tag.contains("live") || tag.getBoolean("live"));
        if (tag.contains("source")) {
            entityData.set(SOURCE_NAME, tag.getString("source"));
        }
        entityData.set(RESOLUTION, tag.getInt("resolution"));
        entityData.set(FPS, tag.contains("fps") ? tag.getInt("fps") : 30);
        entityData.set(FOV, tag.contains("fov") ? tag.getFloat("fov") : 70.0F);
        entityData.set(MAX_SPEED, tag.contains("maxSpeed") ? tag.getFloat("maxSpeed") : DEFAULT_MAX_SPEED);
        if (tag.contains("path")) {
            path.load(tag.getCompound("path"));
            syncPath();
        }
        if (tag.contains("homeX")) {
            homePos = new Vec3(tag.getDouble("homeX"), tag.getDouble("homeY"), tag.getDouble("homeZ"));
        }
    }

    @Override
    protected void addAdditionalSaveData(CompoundTag tag) {
        tag.putFloat("heading", heading());
        tag.putFloat("pitch", gimbalPitch());
        tag.putBoolean("flying", isFlying());
        tag.putBoolean("live", isLive());
        tag.putString("source", getSourceName());
        tag.putInt("resolution", getResolutionIndex());
        tag.putInt("fps", getFps());
        tag.putFloat("fov", getFov());
        tag.putFloat("maxSpeed", getMaxSpeed());
        tag.put("path", path.save());
        if (homePos != null) {
            tag.putDouble("homeX", homePos.x);
            tag.putDouble("homeY", homePos.y);
            tag.putDouble("homeZ", homePos.z);
        }
    }

    @Nullable
    public static DroneEntity find(Level level, UUID id) {
        if (id == null) {
            return null;
        }
        if (level instanceof ServerLevel server) {
            Entity entity = server.getEntity(id);
            return entity instanceof DroneEntity drone ? drone : null;
        }
        return null;
    }
}
