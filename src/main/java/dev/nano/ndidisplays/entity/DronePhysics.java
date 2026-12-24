package dev.nano.ndidisplays.entity;

import dev.nano.ndidisplays.block.Clamps;
import dev.nano.ndidisplays.client.DroneFlightControl;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;

import javax.annotation.Nullable;

/**
 * Pure, deterministic quadcopter flight-dynamics engine: GPS-stabilized hover,
 * asymmetric climb/descent, aerodynamic drag, predictive airframe banking,
 * rotor RPM spool-up/down, and 3-phase Return-to-Home (RTH) autopilot.
 */
public final class DronePhysics {

    public enum FlightState {
        LANDED, HOVER, CRUISE, BRAKE, RTH, PATH;

        public static FlightState byOrdinal(int ord) {
            FlightState[] vals = values();
            return ord >= 0 && ord < vals.length ? vals[ord] : LANDED;
        }
    }

    public enum RthPhase {
        NONE, CLIMB, TRANSIT, DESCEND
    }

    /** Climb ticks in a row held back by something overhead before return-to-home goes on at that height. */
    public static final int RTH_CLIMB_STALL_TICKS = 8;

    /**
     * @param blockedClimbTicks return-to-home climb ticks in a row that moved up but gained no height
     */
    public record StepInput(
            Vec3 pos,
            Vec3 velocity,
            float headingDeg,
            float bodyPitch,
            float bodyRoll,
            float rotorRpm,
            boolean flying,
            boolean onGround,
            boolean piloted,
            boolean braking,
            float forward,
            float strafe,
            float vertical,
            float maxSpeed,
            DroneFlightControl.FlightMode mode,
            @Nullable Vec3 homePos,
            RthPhase rthPhase,
            int blockedClimbTicks) {

        /** A step with nothing in the way of the climb. */
        public StepInput(Vec3 pos, Vec3 velocity, float headingDeg, float bodyPitch, float bodyRoll,
                float rotorRpm, boolean flying, boolean onGround, boolean piloted, boolean braking,
                float forward, float strafe, float vertical, float maxSpeed,
                DroneFlightControl.FlightMode mode, @Nullable Vec3 homePos, RthPhase rthPhase) {
            this(pos, velocity, headingDeg, bodyPitch, bodyRoll, rotorRpm, flying, onGround, piloted, braking,
                    forward, strafe, vertical, maxSpeed, mode, homePos, rthPhase, 0);
        }
    }

    public record StepResult(
            Vec3 velocity,
            float bodyPitch,
            float bodyRoll,
            float rotorRpm,
            boolean flying,
            boolean hopTakeoff,
            FlightState state,
            RthPhase rthPhase,
            float rthHeadingDeg,
            boolean rthHasHeading) {
    }

    private DronePhysics() {
    }

    public static StepResult step(StepInput in) {
        Vec3 pos = in.pos;
        Vec3 velocity = in.velocity;
        boolean flying = in.flying;
        RthPhase rthPhase = in.rthPhase;
        float maxSpeed = Clamps.f(in.maxSpeed, 1.0F, 16.0F, DroneEntity.DEFAULT_MAX_SPEED);
        DroneFlightControl.FlightMode mode = in.mode == null ? DroneFlightControl.FlightMode.NORMAL : in.mode;

        float forward = Clamps.f(in.forward, -1.0F, 1.0F, 0.0F);
        float strafe = Clamps.f(in.strafe, -1.0F, 1.0F, 0.0F);
        float vertical = Clamps.f(in.vertical, -1.0F, 1.0F, 0.0F);

        boolean pilotOverride = Math.abs(forward) > 0.15F
                || Math.abs(strafe) > 0.15F
                || Math.abs(vertical) > 0.15F
                || in.braking;

        if (rthPhase != RthPhase.NONE && (in.homePos == null || pilotOverride)) {
            rthPhase = RthPhase.NONE;
        }

        boolean rthHasHeading = false;
        float rthHeadingDeg = in.headingDeg;
        Vec3 desired = Vec3.ZERO;
        boolean hopTakeoff = false;

        if (rthPhase != RthPhase.NONE && in.homePos != null) {
            flying = true;
            if (in.onGround) {
                hopTakeoff = true;
            }
            Vec3 home = in.homePos;
            double dx = home.x - pos.x;
            double dz = home.z - pos.z;
            double distHoriz = Math.hypot(dx, dz);

            switch (rthPhase) {
                case CLIMB -> {
                    // Under a ceiling the climb stalls: carry on at the height reached. Speed says nothing
                    // here: a hovering drone has none yet, and one pushing at a ceiling keeps its own.
                    boolean stalled = in.blockedClimbTicks >= RTH_CLIMB_STALL_TICKS;
                    if (pos.y >= home.y + 5.6 || stalled) {
                        rthPhase = RthPhase.TRANSIT;
                    } else {
                        desired = new Vec3(0.0, maxSpeed * 0.60, 0.0);
                    }
                }
                case TRANSIT -> {
                    if (distHoriz < 0.5) {
                        rthPhase = RthPhase.DESCEND;
                    } else {
                        rthHeadingDeg = (float) Math.toDegrees(Math.atan2(-dx, dz));
                        rthHasHeading = true;
                        double spd = maxSpeed * 0.75 * Mth.clamp((float) (distHoriz / 4.0), 0.25F, 1.0F);
                        desired = new Vec3(dx / distHoriz * spd, 0.0, dz / distHoriz * spd);
                    }
                }
                case DESCEND -> {
                    if (in.onGround || pos.y <= home.y + 0.5) {
                        rthPhase = RthPhase.NONE;
                        flying = false;
                        velocity = Vec3.ZERO;
                        desired = Vec3.ZERO;
                    } else {
                        desired = new Vec3(
                                Mth.clamp(dx * 1.5, -1.5, 1.5),
                                -maxSpeed * 0.35,
                                Mth.clamp(dz * 1.5, -1.5, 1.5));
                    }
                }
                case NONE -> {
                }
            }
        } else {
            boolean braking = in.piloted && in.braking;
            if (braking) {
                forward = 0.0F;
                strafe = 0.0F;
                vertical = 0.0F;
            }

            boolean commanded = in.piloted && !braking && (Math.abs(forward) > 0.01F
                    || Math.abs(strafe) > 0.01F
                    || Math.abs(vertical) > 0.01F);
            boolean climb = !braking && vertical > 0.05F;

            if (commanded || climb) {
                flying = true;
            }
            if (commanded && in.onGround) {
                hopTakeoff = true;
            }

            // Gentle auto-land: holding descend on the ground disarms cleanly.
            if (flying && in.onGround && in.piloted && vertical < -0.5F
                    && velocity.horizontalDistanceSqr() < 0.15) {
                flying = false;
                velocity = Vec3.ZERO;
            }

            if (in.piloted && !braking && flying) {
                float yawRad = (float) Math.toRadians(in.headingDeg);
                Vec3 look = new Vec3(-Math.sin(yawRad), 0.0, Math.cos(yawRad));
                Vec3 left = new Vec3(look.z, 0.0, -look.x);
                Vec3 horiz = look.scale(forward).add(left.scale(strafe));
                if (horiz.lengthSqr() > 1.0) {
                    horiz = horiz.normalize();
                }
                // Realistic asymmetric vertical response: descent is slower to avoid vortex-ring instability.
                float vScale = vertical >= 0.0F ? mode.vertScale() : mode.vertScale() * 0.72F;
                desired = horiz.scale(maxSpeed * mode.horizScale())
                        .add(0.0, vertical * maxSpeed * vScale, 0.0);
            }
        }

        Vec3 nextVel;
        boolean brakingActive = in.piloted && in.braking && rthPhase == RthPhase.NONE;
        if (flying) {
            if (hopTakeoff) {
                velocity = new Vec3(velocity.x, Math.max(velocity.y, desired.y > 0.4 ? 6.0 : 3.5), velocity.z);
            }
            float accel = brakingActive ? 0.58F : (rthPhase != RthPhase.NONE ? 0.24F : mode.accelFactor());
            nextVel = velocity.add(desired.subtract(velocity).scale(accel));
            double speed = nextVel.length();
            if (speed > 0.01 && !brakingActive) {
                nextVel = nextVel.scale(1.0 - Math.min(0.04, 0.0025 * speed));
            }
            if (brakingActive && nextVel.lengthSqr() < 0.0025) {
                nextVel = Vec3.ZERO;
            }
            if (!in.piloted && rthPhase == RthPhase.NONE) {
                nextVel = nextVel.scale(0.90);
                if (in.onGround && nextVel.lengthSqr() < 0.04) {
                    nextVel = Vec3.ZERO;
                    flying = false;
                }
            }
        } else {
            nextVel = new Vec3(0.0, in.onGround ? 0.0 : -0.08, 0.0);
        }

        float effectiveHeading = rthHasHeading ? rthHeadingDeg : in.headingDeg;
        float yawRad = (float) Math.toRadians(effectiveHeading);
        Vec3 look = new Vec3(-Math.sin(yawRad), 0.0, Math.cos(yawRad));
        Vec3 left = new Vec3(look.z, 0.0, -look.x);
        double localFwd = nextVel.dot(look) + (desired.dot(look) - nextVel.dot(look)) * 0.45;
        double localLeft = nextVel.dot(left) + (desired.dot(left) - nextVel.dot(left)) * 0.45;
        float horizRef = Math.max(1.0F, maxSpeed * mode.horizScale());
        float targetPitch = flying
                ? Clamps.f((float) (localFwd / horizRef) * mode.maxTiltDeg(), -mode.maxTiltDeg(), mode.maxTiltDeg(), 0.0F)
                : 0.0F;
        float targetRoll = flying
                ? Clamps.f((float) (-localLeft / horizRef) * mode.maxTiltDeg(), -mode.maxTiltDeg(), mode.maxTiltDeg(), 0.0F)
                : 0.0F;
        float nextBodyPitch = Mth.lerp(0.28F, in.bodyPitch, targetPitch);
        float nextBodyRoll = Mth.lerp(0.28F, in.bodyRoll, targetRoll);

        float targetRpm = flying
                ? Mth.clamp(0.62F + (float) (nextVel.length() / Math.max(1.0F, maxSpeed)) * 0.34F
                        + Math.max(0.0F, vertical) * 0.08F, 0.60F, 1.0F)
                : 0.0F;
        float nextRpm = approach(in.rotorRpm, targetRpm, targetRpm > in.rotorRpm ? 0.12F : 0.08F);

        FlightState state;
        if (!flying) {
            state = FlightState.LANDED;
        } else if (rthPhase != RthPhase.NONE) {
            state = FlightState.RTH;
        } else if (brakingActive) {
            state = FlightState.BRAKE;
        } else if (nextVel.lengthSqr() > 0.25) {
            state = FlightState.CRUISE;
        } else {
            state = FlightState.HOVER;
        }

        return new StepResult(nextVel, nextBodyPitch, nextBodyRoll, nextRpm, flying,
                hopTakeoff, state, rthPhase, rthHeadingDeg, rthHasHeading);
    }

    private static float approach(float current, float target, float maxDelta) {
        if (current < target) {
            return Math.min(target, current + maxDelta);
        }
        return Math.max(target, current - maxDelta);
    }
}
