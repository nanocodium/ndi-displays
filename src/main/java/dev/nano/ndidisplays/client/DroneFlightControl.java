package dev.nano.ndidisplays.client;

import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;

/**
 * Pure 1:1 drone flight-control math: stick modes (FPS, FPS swapped, RC Mode 1-4),
 * flight speed/response modes (Cine / Normal / Sport), radial deadzones,
 * and exponential stick response curves.
 */
public final class DroneFlightControl {

    public static final float DEFAULT_DEADZONE = 0.14F;

    /**
     * Standard RC transmitter stick layouts plus FPS-style layouts.
     * FPS (default): left stick looks, right stick moves, triggers climb and descend.
     * FPS_SWAPPED trades the two sticks. Mode 2 matches DJI / Betaflight / real-world camera drones:
     * Left stick = Throttle + Yaw, Right stick = Pitch (Forward/Back) + Roll (Strafe).
     */
    public enum StickMode {
        MODE_2("mode_2", "M2"),
        MODE_1("mode_1", "M1"),
        MODE_3("mode_3", "M3"),
        MODE_4("mode_4", "M4"),
        FPS("fps", "FPS"),
        FPS_SWAPPED("fps_swapped", "FPS-S");

        private final String key;
        private final String badge;

        StickMode(String key, String badge) {
            this.key = key;
            this.badge = badge;
        }

        public String badge() {
            return badge;
        }

        public Component label() {
            return Component.translatable("gui.ndidisplays.pad.stick_mode." + key);
        }
    }

    /**
     * Real-world camera-drone flight modes balancing speed, stick expo,
     * acceleration damping, and maximum airframe bank angle.
     */
    public enum FlightMode {
        CINE(0, "CINE", 0.35F, 0.40F, 65.0F, 45.0F, 0.55F, 0.14F, 6.0F),
        NORMAL(1, "NORM", 0.75F, 0.75F, 130.0F, 75.0F, 0.35F, 0.26F, 13.0F),
        SPORT(2, "SPORT", 1.00F, 1.00F, 220.0F, 110.0F, 0.20F, 0.42F, 22.0F);

        private final int id;
        private final String shortLabel;
        private final float horizScale;
        private final float vertScale;
        private final float yawDegPerSec;
        private final float gimbalDegPerSec;
        private final float expo;
        private final float accelFactor;
        private final float maxTiltDeg;

        FlightMode(int id, String shortLabel, float horizScale, float vertScale,
                   float yawDegPerSec, float gimbalDegPerSec, float expo,
                   float accelFactor, float maxTiltDeg) {
            this.id = id;
            this.shortLabel = shortLabel;
            this.horizScale = horizScale;
            this.vertScale = vertScale;
            this.yawDegPerSec = yawDegPerSec;
            this.gimbalDegPerSec = gimbalDegPerSec;
            this.expo = expo;
            this.accelFactor = accelFactor;
            this.maxTiltDeg = maxTiltDeg;
        }

        public int id() {
            return id;
        }

        public String shortLabel() {
            return shortLabel;
        }

        public float horizScale() {
            return horizScale;
        }

        public float vertScale() {
            return vertScale;
        }

        public float yawDegPerSec() {
            return yawDegPerSec;
        }

        public float gimbalDegPerSec() {
            return gimbalDegPerSec;
        }

        public float expo() {
            return expo;
        }

        public float accelFactor() {
            return accelFactor;
        }

        public float maxTiltDeg() {
            return maxTiltDeg;
        }

        public FlightMode next() {
            FlightMode[] vals = values();
            return vals[(ordinal() + 1) % vals.length];
        }

        public FlightMode prev() {
            FlightMode[] vals = values();
            return vals[(ordinal() + vals.length - 1) % vals.length];
        }

        public static FlightMode byId(int id) {
            for (FlightMode m : values()) {
                if (m.id == id) {
                    return m;
                }
            }
            return NORMAL;
        }

        public Component label() {
            return Component.translatable("gui.ndidisplays.drone.flight_mode." + shortLabel.toLowerCase());
        }
    }

    public record ControlOutput(float forward, float strafe, float vertical,
                                float yawRate, float gimbalPitchRate) {
    }

    private DroneFlightControl() {
    }

    /**
     * Circular deadzone preserving smooth diagonal stick response.
     * Inside {@code deadzone}, returns {@code {0, 0}}; outside, rescales smoothly to {@code [0, 1]}.
     */
    public static float[] applyRadialDeadzone(float x, float y, float deadzone) {
        if (!Float.isFinite(x) || !Float.isFinite(y)) {
            return new float[]{0.0F, 0.0F};
        }
        float mag = (float) Math.hypot(x, y);
        if (mag <= deadzone || mag < 1.0E-5F) {
            return new float[]{0.0F, 0.0F};
        }
        float scaled = Mth.clamp((mag - deadzone) / (1.0F - deadzone), 0.0F, 1.0F);
        float factor = scaled / mag;
        return new float[]{
                Mth.clamp(x * factor, -1.0F, 1.0F),
                Mth.clamp(y * factor, -1.0F, 1.0F)
        };
    }

    /**
     * Cubic exponential curve for fine hover precision near center while retaining full deflection.
     */
    public static float applyExpo(float value, float expo) {
        if (!Float.isFinite(value)) {
            return 0.0F;
        }
        float v = Mth.clamp(value, -1.0F, 1.0F);
        float e = Mth.clamp(expo, 0.0F, 1.0F);
        return Mth.clamp(e * v * v * v + (1.0F - e) * v, -1.0F, 1.0F);
    }

    /**
     * Maps normalized stick axes ({@code lx, ly, rx, ry} in {@code [-1, 1]} with GLFW Y-down sign)
     * and analog triggers ({@code lt, rt} in {@code [0, 1]}) to drone flight axes according to {@code mode}.
     */
    public static ControlOutput mapSticks(StickMode mode, float lx, float ly, float rx, float ry,
                                          float lt, float rt, boolean invertGimbalY, float expo) {
        float[] left = applyRadialDeadzone(lx, ly, DEFAULT_DEADZONE);
        float[] right = applyRadialDeadzone(rx, ry, DEFAULT_DEADZONE);
        float slx = applyExpo(left[0], expo);
        float sly = applyExpo(left[1], expo);
        float srx = applyExpo(right[0], expo);
        float sry = applyExpo(right[1], expo);

        float clampedLt = Mth.clamp(Float.isFinite(lt) ? lt : 0.0F, 0.0F, 1.0F);
        float clampedRt = Mth.clamp(Float.isFinite(rt) ? rt : 0.0F, 0.0F, 1.0F);
        // Trigger gimbal tilt: RT pitches nose/lens up (negative xRot), LT pitches down (positive xRot).
        float triggerGimbal = (clampedLt - clampedRt) * (invertGimbalY ? -1.0F : 1.0F);

        return switch (mode) {
            case MODE_2 -> new ControlOutput(-sry, -srx, -sly, slx, triggerGimbal);
            case MODE_1 -> new ControlOutput(-sly, -srx, -sry, slx, triggerGimbal);
            case MODE_3 -> new ControlOutput(-sly, -slx, -sry, srx, triggerGimbal);
            case MODE_4 -> new ControlOutput(-sry, -slx, -sly, srx, triggerGimbal);
            case FPS -> new ControlOutput(-sry, -srx, clampedRt - clampedLt, slx,
                    invertGimbalY ? -sly : sly);
            case FPS_SWAPPED -> new ControlOutput(-sly, -slx, clampedRt - clampedLt, srx,
                    invertGimbalY ? -sry : sry);
        };
    }
}
