package dev.nano.ndidisplays.client;

import dev.nano.ndidisplays.ClientConfig;
import net.minecraft.util.Mth;
import org.lwjgl.glfw.GLFW;
import org.lwjgl.glfw.GLFWGamepadState;

import javax.annotation.Nullable;
import java.nio.ByteBuffer;
import java.nio.FloatBuffer;
import java.util.Locale;

/**
 * Xbox / PlayStation (PS4 DualShock 4, PS5 DualSense) / generic / D-input pads for FPV.
 * Translates controller hardware inputs into {@link DroneFlightControl} 1:1 RC drone axes.
 */
public final class DroneGamepad {

    public static final float DEADZONE = DroneFlightControl.DEFAULT_DEADZONE;
    public static final float LOOK_DEG_PER_TICK = 8.5F;
    /** Full-stick look speed, degrees per second. */
    public static final float LOOK_DEG_PER_SEC = 220.0F;

    public enum ControllerFamily {
        STANDARD_GAMEPAD("Pad"),
        XBOX("Xbox"),
        PS4("PS4"),
        PS5("PS5"),
        GENERIC("Generic");

        private final String label;

        ControllerFamily(String label) {
            this.label = label;
        }

        public String label() {
            return label;
        }
    }

    public record Snapshot(int jid, String name, boolean isGamepad,
                           boolean[] buttons, float[] axes, float[] rawAxes) {
    }

    public record Bindings(
            PadBinding climb, PadBinding descend, PadBinding exit, PadBinding menu,
            PadBinding waypoint, PadBinding pathPlay, PadBinding pathStop,
            PadBinding modeNext, PadBinding modePrev,
            PadBinding gimbalReset, PadBinding brake) {

        public static Bindings defaults() {
            return new Bindings(
                    PadBinding.parse("button:0+axis:5"),
                    PadBinding.parse("axis:4"),
                    PadBinding.parse("button:1+button:6"),
                    PadBinding.parse("button:7"),
                    PadBinding.parse("button:3"),
                    PadBinding.parse("unbound"),
                    PadBinding.parse("unbound"),
                    PadBinding.parse("button:5"),
                    PadBinding.parse("button:4"),
                    PadBinding.parse("button:10"),
                    PadBinding.parse("button:9")
            );
        }

        public static Bindings fromConfig() {
            return new Bindings(
                    PadBinding.parse(ClientConfig.DRONE_PAD_CLIMB.get()),
                    PadBinding.parse(ClientConfig.DRONE_PAD_DESCEND.get()),
                    PadBinding.parse(ClientConfig.DRONE_PAD_EXIT.get()),
                    PadBinding.parse(ClientConfig.DRONE_PAD_MENU.get()),
                    PadBinding.parse(ClientConfig.DRONE_PAD_WAYPOINT.get()),
                    PadBinding.parse(ClientConfig.DRONE_PAD_PATH_PLAY.get()),
                    PadBinding.parse(ClientConfig.DRONE_PAD_PATH_STOP.get()),
                    PadBinding.parse(ClientConfig.DRONE_PAD_MODE_NEXT.get()),
                    PadBinding.parse(ClientConfig.DRONE_PAD_MODE_PREV.get()),
                    PadBinding.parse(ClientConfig.DRONE_PAD_GIMBAL_RESET.get()),
                    PadBinding.parse(ClientConfig.DRONE_PAD_BRAKE.get())
            );
        }
    }

    public record State(
            float forward, float strafe, float vertical,
            float yawRate, float gimbalPitchRate,
            float lx, float ly, float rx, float ry,
            boolean exit, boolean menu, boolean addWaypoint,
            boolean pathPlay, boolean pathStop,
            boolean modeNext, boolean modePrev,
            boolean gimbalReset, boolean brake,
            ControllerFamily family) {

        /** Legacy compatibility accessor for callers expecting climb magnitude. */
        public float up() {
            return Math.max(0.0F, vertical);
        }

        /** Legacy compatibility accessor for callers expecting descend magnitude. */
        public float down() {
            return Math.max(0.0F, -vertical);
        }

        /** Legacy compatibility accessor for callers expecting yaw rate. */
        public float lookYaw() {
            return yawRate;
        }

        /** Legacy compatibility accessor for callers expecting pitch rate. */
        public float lookPitch() {
            return gimbalPitchRate;
        }
    }

    private static final GLFWGamepadState PAD = GLFWGamepadState.create();
    private static final boolean[] HELD = new boolean[8];
    @Nullable
    private static State lastState;
    /** Axes that have sat near 0 are sticks. Triggers rest at -1 and never get marked. */
    private static final boolean[] CENTERED_MAPPED = new boolean[16];
    private static final boolean[] CENTERED_RAW = new boolean[16];

    private DroneGamepad() {
    }

    public static ControllerFamily detectFamily(@Nullable String name, boolean isGamepad) {
        String lower = name == null ? "" : name.toLowerCase(Locale.ROOT);
        if (lower.contains("xbox") || lower.contains("xinput")
                || lower.contains("x-box") || lower.contains("045e-")) {
            return ControllerFamily.XBOX;
        }
        if (lower.contains("dualsense") || lower.contains("ps5")
                || lower.contains("054c-0ce6") || lower.contains("054c-0df2")) {
            return ControllerFamily.PS5;
        }
        if (lower.contains("dualshock") || lower.contains("ps4")
                || lower.contains("sony") || lower.contains("wireless controller")
                || lower.contains("054c-05c4") || lower.contains("054c-09cc")) {
            return ControllerFamily.PS4;
        }
        return isGamepad ? ControllerFamily.STANDARD_GAMEPAD : ControllerFamily.GENERIC;
    }

    @Nullable
    public static State poll() {
        return poll(DroneFlightControl.FlightMode.NORMAL);
    }

    /**
     * Reads continuous sticks, triggers, and held brake at render-frame rate without
     * consuming rising-edge button events (which are latched once per tick in {@link #poll}).
     */
    @Nullable
    public static State pollSticks(DroneFlightControl.FlightMode flightMode) {
        Snapshot bestSnap = selectActiveSnapshot();
        if (bestSnap == null) {
            return null;
        }
        noteCenters(bestSnap.axes, CENTERED_MAPPED);
        noteCenters(bestSnap.rawAxes, CENTERED_RAW);
        return evaluateConfigured(bestSnap, flightMode);
    }

    @Nullable
    public static State poll(DroneFlightControl.FlightMode flightMode) {
        Snapshot bestSnap = selectActiveSnapshot();
        if (bestSnap == null) {
            java.util.Arrays.fill(HELD, false);
            lastState = null;
            return null;
        }

        noteCenters(bestSnap.axes, CENTERED_MAPPED);
        noteCenters(bestSnap.rawAxes, CENTERED_RAW);

        State raw = evaluateConfigured(bestSnap, flightMode);
        lastState = new State(
                raw.forward, raw.strafe, raw.vertical,
                raw.yawRate, raw.gimbalPitchRate,
                raw.lx, raw.ly, raw.rx, raw.ry,
                rising(raw.exit, 0),
                rising(raw.menu, 1),
                rising(raw.addWaypoint, 2),
                rising(raw.pathPlay, 3),
                rising(raw.pathStop, 4),
                rising(raw.modeNext, 5),
                rising(raw.modePrev, 6),
                rising(raw.gimbalReset, 7),
                raw.brake,
                raw.family);
        return lastState;
    }

    private static State evaluateConfigured(Snapshot snap, DroneFlightControl.FlightMode flightMode) {
        StickBinding move = StickBinding.parse(ClientConfig.DRONE_PAD_MOVE_STICK.get());
        StickBinding look = StickBinding.parse(ClientConfig.DRONE_PAD_LOOK_STICK.get());
        boolean invertLook = ClientConfig.DRONE_PAD_INVERT_LOOK_Y.get();
        DroneFlightControl.StickMode stickMode = ClientConfig.DRONE_STICK_MODE.get();
        Bindings bindings = Bindings.fromConfig();
        return evaluate(snap, stickMode, flightMode, move, look, invertLook, bindings);
    }

    /**
     * Pure evaluation of a controller {@link Snapshot} into 1:1 drone flight controls.
     * Safe to invoke offline/in tests with synthetic snapshots for any controller family.
     */
    public static State evaluate(Snapshot snap, DroneFlightControl.StickMode stickMode,
                                 DroneFlightControl.FlightMode flightMode,
                                 StickBinding move, StickBinding look, boolean invertLook) {
        return evaluate(snap, stickMode, flightMode, move, look, invertLook, Bindings.defaults());
    }

    public static State evaluate(Snapshot snap, DroneFlightControl.StickMode stickMode,
                                 DroneFlightControl.FlightMode flightMode,
                                 StickBinding move, StickBinding look, boolean invertLook,
                                 Bindings bindings) {
        ControllerFamily family = detectFamily(snap.name, snap.isGamepad);
        float[] leftXY;
        float[] rightXY;
        float lt;
        float rt;

        boolean defaultLeft = move.equals(StickBinding.left());
        boolean defaultRight = look.equals(StickBinding.right());

        if (snap.isGamepad && defaultLeft && defaultRight) {
            leftXY = new float[]{axisAt(snap.axes, 0), axisAt(snap.axes, 1)};
            rightXY = new float[]{axisAt(snap.axes, 2), axisAt(snap.axes, 3)};
            lt = trigger(axisAt(snap.axes, 4));
            rt = trigger(axisAt(snap.axes, 5));
        } else if (!snap.isGamepad && defaultLeft && defaultRight
                && snap.rawAxes.length >= 6
                && looksLikeEvdevTriggerSplit(snap.rawAxes)) {
            // Linux evdev Xbox / PS4 / PS5 raw axes: LS=(0,1), LT=2, RS=(3,4), RT=5
            leftXY = new float[]{snap.rawAxes[0], snap.rawAxes[1]};
            rightXY = new float[]{snap.rawAxes[3], snap.rawAxes[4]};
            lt = trigger(snap.rawAxes[2]);
            rt = trigger(snap.rawAxes[5]);
        } else if (!snap.isGamepad && defaultLeft && defaultRight
                && (family == ControllerFamily.PS4 || family == ControllerFamily.PS5)
                && snap.rawAxes.length >= 6
                && looksLikeWindowsDInputDualShock(snap.rawAxes)) {
            // Windows DirectInput DualShock 4 / DualSense: LS=(0,1), RS=(2,5), L2=3, R2=4
            leftXY = new float[]{snap.rawAxes[0], snap.rawAxes[1]};
            rightXY = new float[]{snap.rawAxes[2], snap.rawAxes[5]};
            lt = trigger(snap.rawAxes[3]);
            rt = trigger(snap.rawAxes[4]);
        } else {
            leftXY = bestRawMove(snap, move);
            rightXY = bestRawLook(snap, look);
            if (snap.isGamepad) {
                lt = trigger(axisAt(snap.axes, 4));
                rt = trigger(axisAt(snap.axes, 5));
            } else if (looksLikeEvdevTriggerSplit(snap.rawAxes)) {
                lt = trigger(snap.rawAxes[2]);
                rt = trigger(snap.rawAxes[5]);
            } else {
                lt = snap.axes.length > 4 ? trigger(snap.axes[4]) : 0.0F;
                rt = snap.axes.length > 5 ? trigger(snap.axes[5]) : 0.0F;
            }
        }

        DroneFlightControl.ControlOutput mapped = DroneFlightControl.mapSticks(
                stickMode, leftXY[0], leftXY[1], rightXY[0], rightXY[1],
                lt, rt, invertLook, flightMode.expo());

        float vertical = mapped.vertical();
        if (stickMode == DroneFlightControl.StickMode.FPS) {
            float boundVert = analog(bindings.climb, snap) - analog(bindings.descend, snap);
            if (Math.abs(boundVert) > Math.abs(vertical)) {
                vertical = Mth.clamp(boundVert, -1.0F, 1.0F);
            }
        } else {
            // In RC Mode 1-4, triggers tilt the gimbal; button bindings (e.g. A/Cross) still assist climb.
            float btnClimb = analogButtonsOnly(bindings.climb, snap) - analogButtonsOnly(bindings.descend, snap);
            if (Math.abs(btnClimb) > Math.abs(vertical)) {
                vertical = Mth.clamp(btnClimb, -1.0F, 1.0F);
            }
        }

        return new State(
                mapped.forward(), mapped.strafe(), vertical,
                mapped.yawRate(), mapped.gimbalPitchRate(),
                leftXY[0], leftXY[1], rightXY[0], rightXY[1],
                pressed(bindings.exit, snap),
                pressed(bindings.menu, snap),
                pressed(bindings.waypoint, snap),
                pressed(bindings.pathPlay, snap),
                pressed(bindings.pathStop, snap),
                pressed(bindings.modeNext, snap),
                pressed(bindings.modePrev, snap),
                pressed(bindings.gimbalReset, snap),
                pressed(bindings.brake, snap),
                family);
    }

    private static boolean looksLikeEvdevTriggerSplit(float[] raw) {
        return raw.length >= 6 && ((raw[2] < -0.75F && raw[5] < -0.75F)
                || (!CENTERED_RAW[2] && !CENTERED_RAW[5] && (CENTERED_RAW[3] || CENTERED_RAW[4])));
    }

    private static boolean looksLikeWindowsDInputDualShock(float[] raw) {
        return raw.length >= 6 && (raw[3] < -0.75F || raw[4] < -0.75F);
    }

    private static float axisAt(float[] axes, int index) {
        return axes != null && index >= 0 && index < axes.length ? axes[index] : 0.0F;
    }

    private static float[] bestRawMove(Snapshot snap, StickBinding calibrated) {
        return strongestPair(
                rawPair(snap.rawAxes, calibrated.xAxis(), calibrated.yAxis(), calibrated.invertX(), calibrated.invertY()),
                rawPair(snap.axes, calibrated.xAxis(), calibrated.yAxis(), calibrated.invertX(), calibrated.invertY()),
                rawPair(snap.axes, 0, 1, false, false),
                rawPair(snap.rawAxes, 0, 1, false, false));
    }

    /** GLFW gamepad RS is 2/3; D-input Xbox is often 3/4 or 4/5. */
    private static final int[][] LOOK_PAIRS = {{2, 3}, {3, 4}, {4, 5}, {2, 4}};

    private static float[] bestRawLook(Snapshot snap, StickBinding calibrated) {
        float[] best = rawLookPair(snap.rawAxes, CENTERED_RAW, calibrated.xAxis(), calibrated.yAxis(),
                calibrated.invertX(), calibrated.invertY());
        best = strongerPair(best, rawLookPair(snap.axes, CENTERED_MAPPED, calibrated.xAxis(),
                calibrated.yAxis(), calibrated.invertX(), calibrated.invertY()));
        for (int[] p : LOOK_PAIRS) {
            best = strongerPair(best, rawLookPair(snap.axes, CENTERED_MAPPED, p[0], p[1], false, false));
            best = strongerPair(best, rawLookPair(snap.rawAxes, CENTERED_RAW, p[0], p[1], false, false));
        }
        return best;
    }

    private static void noteCenters(float[] axes, boolean[] centered) {
        if (axes == null) {
            return;
        }
        int n = Math.min(axes.length, centered.length);
        for (int i = 0; i < n; i++) {
            if (Math.abs(axes[i]) < 0.30F) {
                centered[i] = true;
            }
        }
    }

    private static float[] rawPair(float[] axes, int x, int y, boolean invX, boolean invY) {
        return rawLookPair(axes, null, x, y, invX, invY);
    }

    private static float[] rawLookPair(float[] axes, @Nullable boolean[] centered,
                                       int x, int y, boolean invX, boolean invY) {
        if (axes == null || x < 0 || y < 0 || x >= axes.length || y >= axes.length) {
            return new float[]{0.0F, 0.0F};
        }
        if (centered != null) {
            if (x >= centered.length || y >= centered.length) {
                return new float[]{0.0F, 0.0F};
            }
            if (!centered[x] || !centered[y]) {
                return new float[]{0.0F, 0.0F};
            }
        } else if (axes[x] < -0.85F || axes[y] < -0.85F) {
            return new float[]{0.0F, 0.0F};
        }
        float ax = Math.abs(axes[x]) < DEADZONE ? 0.0F : axes[x];
        float ay = Math.abs(axes[y]) < DEADZONE ? 0.0F : axes[y];
        return new float[]{invX ? -ax : ax, invY ? -ay : ay};
    }

    private static float[] strongerPair(float[] a, float[] b) {
        float ea = Math.abs(a[0]) + Math.abs(a[1]);
        float eb = Math.abs(b[0]) + Math.abs(b[1]);
        return eb > ea ? b : a;
    }

    @SafeVarargs
    private static float[] strongestPair(float[]... pairs) {
        float[] best = pairs[0];
        for (int i = 1; i < pairs.length; i++) {
            best = strongerPair(best, pairs[i]);
        }
        return best;
    }

    @Nullable
    public static State lastState() {
        return lastState;
    }

    /** Remember the pad used during calibration so flight does not pick a ghost device. */
    public static void rememberActivePad() {
        Snapshot snap = selectActiveSnapshot();
        if (snap == null) {
            return;
        }
        String guid = GLFW.glfwGetJoystickGUID(snap.jid);
        ClientConfig.DRONE_PAD_GUID.set(guid == null ? "" : guid);
        ClientConfig.SPEC.save();
    }

    /**
     * First button or trigger currently held — used by the bind-capture UI.
     * Sticks are ignored so looking around does not steal a binding.
     */
    public static PadBinding.Part capture() {
        Snapshot snap = selectActiveSnapshot();
        if (snap == null) {
            return null;
        }
        for (int i = 0; i < snap.buttons.length; i++) {
            if (snap.buttons[i]) {
                return new PadBinding.Part(PadBinding.Kind.BUTTON, i);
            }
        }
        for (int i = 4; i < snap.axes.length; i++) {
            if (trigger(snap.axes[i]) > 0.55F) {
                return new PadBinding.Part(PadBinding.Kind.AXIS, i);
            }
        }
        return null;
    }

    /** Full hardware axes for the calibration meters. */
    @Nullable
    public static float[] rawAxes() {
        Snapshot snap = selectActiveSnapshot();
        if (snap == null) {
            return null;
        }
        float[] src = snap.rawAxes.length >= 2 ? snap.rawAxes : snap.axes;
        return src.clone();
    }

    @Nullable
    public static String activePadName() {
        Snapshot snap = selectActiveSnapshot();
        if (snap == null) {
            return null;
        }
        return snap.name.isBlank() ? null : snap.name;
    }

    public static boolean anyPadPresent() {
        for (int jid = GLFW.GLFW_JOYSTICK_1; jid <= GLFW.GLFW_JOYSTICK_LAST; jid++) {
            if (GLFW.glfwJoystickPresent(jid)) {
                return true;
            }
        }
        return false;
    }

    public static float deadzone(float value) {
        float abs = Math.abs(value);
        if (abs < DEADZONE) {
            return 0.0F;
        }
        float scaled = (abs - DEADZONE) / (1.0F - DEADZONE);
        return Math.copySign(Mth.clamp(scaled, 0.0F, 1.0F), value);
    }

    private static boolean rising(boolean down, int slot) {
        boolean was = HELD[slot];
        HELD[slot] = down;
        return down && !was;
    }

    private static boolean pressed(PadBinding binding, Snapshot snap) {
        return analog(binding, snap) > 0.45F;
    }

    private static float analog(PadBinding binding, Snapshot snap) {
        float max = 0.0F;
        for (PadBinding.Part part : binding.parts()) {
            if (part.kind() == PadBinding.Kind.BUTTON
                    && part.index() < snap.buttons.length && snap.buttons[part.index()]) {
                max = 1.0F;
            } else if (part.kind() == PadBinding.Kind.AXIS && part.index() < snap.axes.length) {
                max = Math.max(max, trigger(snap.axes[part.index()]));
            }
        }
        return max;
    }

    private static float analogButtonsOnly(PadBinding binding, Snapshot snap) {
        float max = 0.0F;
        for (PadBinding.Part part : binding.parts()) {
            if (part.kind() == PadBinding.Kind.BUTTON
                    && part.index() < snap.buttons.length && snap.buttons[part.index()]) {
                max = 1.0F;
            }
        }
        return max;
    }

    @Nullable
    private static Snapshot selectActiveSnapshot() {
        String preferredGuid = ClientConfig.SPEC.isLoaded() ? ClientConfig.DRONE_PAD_GUID.get() : "";
        Snapshot preferred = null;
        Snapshot best = null;
        float bestEnergy = -1.0F;
        for (int jid = GLFW.GLFW_JOYSTICK_1; jid <= GLFW.GLFW_JOYSTICK_LAST; jid++) {
            if (!GLFW.glfwJoystickPresent(jid)) {
                continue;
            }
            boolean isGamepad = GLFW.glfwJoystickIsGamepad(jid);
            Snapshot snap = isGamepad ? fromGamepad(jid) : fromRaw(jid);
            if (snap == null) {
                continue;
            }
            if (preferredGuid != null && !preferredGuid.isEmpty()) {
                String guid = GLFW.glfwGetJoystickGUID(jid);
                if (preferredGuid.equals(guid)) {
                    preferred = snap;
                }
            }
            float energy = energy(snap);
            if (best == null || energy > bestEnergy) {
                best = snap;
                bestEnergy = energy;
            }
        }
        if (preferred != null && (best == null || bestEnergy < 0.25F)) {
            return preferred;
        }
        return best;
    }

    private static float energy(Snapshot snap) {
        float energy = 0.0F;
        for (float axis : snap.rawAxes) {
            energy += Math.abs(deadzone(axis));
        }
        for (float axis : snap.axes) {
            energy += Math.abs(deadzone(axis));
        }
        for (boolean button : snap.buttons) {
            if (button) {
                energy += 0.15F;
            }
        }
        return energy;
    }

    private static Snapshot fromGamepad(int jid) {
        if (!GLFW.glfwGetGamepadState(jid, PAD)) {
            return fromRaw(jid);
        }
        boolean[] buttons = new boolean[15];
        for (int i = 0; i < buttons.length; i++) {
            buttons[i] = PAD.buttons(i) == GLFW.GLFW_PRESS;
        }
        float[] axes = new float[6];
        for (int i = 0; i < axes.length; i++) {
            axes[i] = PAD.axes(i);
        }
        if (Math.abs(axes[1]) < DEADZONE) {
            if (buttons[GLFW.GLFW_GAMEPAD_BUTTON_DPAD_UP]) {
                axes[1] = -1.0F;
            } else if (buttons[GLFW.GLFW_GAMEPAD_BUTTON_DPAD_DOWN]) {
                axes[1] = 1.0F;
            }
        }
        if (Math.abs(axes[0]) < DEADZONE) {
            if (buttons[GLFW.GLFW_GAMEPAD_BUTTON_DPAD_LEFT]) {
                axes[0] = -1.0F;
            } else if (buttons[GLFW.GLFW_GAMEPAD_BUTTON_DPAD_RIGHT]) {
                axes[0] = 1.0F;
            }
        }
        float[] raw = readRawAxes(jid);
        if (raw.length < 2) {
            raw = axes.clone();
        }
        String name = safeName(jid);
        return new Snapshot(jid, name, true, buttons, axes, raw);
    }

    private static Snapshot fromRaw(int jid) {
        float[] raw = readRawAxes(jid);
        if (raw.length < 2) {
            return null;
        }
        ByteBuffer buttonsBuf = GLFW.glfwGetJoystickButtons(jid);
        boolean[] buttons = new boolean[Math.max(15, buttonsBuf == null ? 0 : buttonsBuf.limit())];
        if (buttonsBuf != null) {
            for (int i = 0; i < buttonsBuf.limit(); i++) {
                buttons[i] = buttonsBuf.get(i) == GLFW.GLFW_PRESS;
            }
        }
        float[] axes = new float[Math.max(6, raw.length)];
        System.arraycopy(raw, 0, axes, 0, raw.length);
        ByteBuffer hats = GLFW.glfwGetJoystickHats(jid);
        if (hats != null && hats.limit() > 0) {
            byte hat = hats.get(0);
            if (Math.abs(axes[1]) < DEADZONE) {
                if ((hat & GLFW.GLFW_HAT_UP) != 0) {
                    axes[1] = -1.0F;
                } else if ((hat & GLFW.GLFW_HAT_DOWN) != 0) {
                    axes[1] = 1.0F;
                }
            }
            if (Math.abs(axes[0]) < DEADZONE) {
                if ((hat & GLFW.GLFW_HAT_LEFT) != 0) {
                    axes[0] = -1.0F;
                } else if ((hat & GLFW.GLFW_HAT_RIGHT) != 0) {
                    axes[0] = 1.0F;
                }
            }
        }
        return new Snapshot(jid, safeName(jid), false, buttons, axes, raw);
    }

    private static String safeName(int jid) {
        String name = GLFW.glfwGetJoystickName(jid);
        return name == null ? "" : name;
    }

    private static float[] readRawAxes(int jid) {
        FloatBuffer axesBuf = GLFW.glfwGetJoystickAxes(jid);
        if (axesBuf == null || axesBuf.limit() < 1) {
            return new float[0];
        }
        float[] axes = new float[axesBuf.limit()];
        for (int i = 0; i < axesBuf.limit(); i++) {
            axes[i] = axesBuf.get(i);
        }
        return axes;
    }

    public static float trigger(float axis) {
        if (!Float.isFinite(axis)) {
            return 0.0F;
        }
        float norm = Mth.clamp((axis + 1.0F) * 0.5F, 0.0F, 1.0F);
        if (norm < 0.08F) {
            return 0.0F;
        }
        return Mth.clamp((norm - 0.08F) / 0.92F, 0.0F, 1.0F);
    }
}
