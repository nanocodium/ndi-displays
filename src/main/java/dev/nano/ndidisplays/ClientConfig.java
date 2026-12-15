package dev.nano.ndidisplays;

import dev.nano.ndidisplays.client.DroneFlightControl;
import net.minecraftforge.common.ForgeConfigSpec;

/**
 * Client settings, chiefly which machine is responsible for putting this world's NDI sources
 * on the network.
 *
 * All NDI work in this mod is client-side, which is right for *receiving* (every viewer pulls
 * a stream itself, like every processor on a real stage network) but wrong for *sending*: on a
 * server every client would render and publish its own copy of every camera. Real productions
 * have one video server, so one machine takes the broadcast role.
 */
public final class ClientConfig {

    public enum BroadcastMode {
        /** Broadcast in singleplayer or when hosting; stay quiet as a client on a server. */
        AUTO,
        /** Always broadcast — the setting for the operator's machine on a server. */
        ALWAYS,
        /** Never broadcast; receive only. */
        NEVER
    }

    /** How sharp the textures of the mod's own models are. */
    public enum ModelQuality {
        HIGH(1), MEDIUM(2), LOW(4);

        /** Both sides of every large model texture are divided by this while it loads. */
        public final int divisor;

        ModelQuality(int divisor) {
            this.divisor = divisor;
        }
    }

    public enum RelayMode {
        /** Use the server relay only for sources this machine cannot receive itself. */
        AUTO,
        /** Always take relayed sources from the server, even ones visible locally. */
        ALWAYS,
        /** Never use the relay; receive NDI locally only. */
        OFF
    }

    public enum ShareMode {
        /** Share local sources only when hosting (singleplayer opened to LAN). */
        AUTO,
        /** Offer local NDI sources to the server relay. Set this on the venue/operator machine. */
        ALWAYS,
        /** Never upload anything. */
        NEVER
    }

    public static final ForgeConfigSpec SPEC;
    public static final ForgeConfigSpec.EnumValue<ModelQuality> MODEL_QUALITY;
    public static final ForgeConfigSpec.BooleanValue LED_PIXELS;
    public static final ForgeConfigSpec.BooleanValue PROJECTOR_BEAM;
    public static final ForgeConfigSpec.EnumValue<RelayMode> RELAY_MODE;
    public static final ForgeConfigSpec.EnumValue<ShareMode> RELAY_SHARE;
    public static final ForgeConfigSpec.EnumValue<BroadcastMode> BROADCAST_MODE;
    public static final ForgeConfigSpec.BooleanValue HANDHELD_BROADCAST;
    public static final ForgeConfigSpec.IntValue HANDHELD_RESOLUTION;
    public static final ForgeConfigSpec.IntValue HANDHELD_FPS;
    public static final ForgeConfigSpec.DoubleValue HANDHELD_LENS;
    public static final ForgeConfigSpec.IntValue CAMERA_RANGE;
    public static final ForgeConfigSpec.BooleanValue CAMERA_RANGE_UNLIMITED;
    public static final int CAMERA_RANGE_MIN = 16;
    public static final int CAMERA_RANGE_MAX = 1024;
    public static final ForgeConfigSpec.ConfigValue<String> DRONE_PAD_CLIMB;
    public static final ForgeConfigSpec.ConfigValue<String> DRONE_PAD_DESCEND;
    public static final ForgeConfigSpec.ConfigValue<String> DRONE_PAD_EXIT;
    public static final ForgeConfigSpec.ConfigValue<String> DRONE_PAD_WAYPOINT;
    public static final ForgeConfigSpec.ConfigValue<String> DRONE_PAD_MENU;
    public static final ForgeConfigSpec.ConfigValue<String> DRONE_PAD_PATH_PLAY;
    public static final ForgeConfigSpec.ConfigValue<String> DRONE_PAD_PATH_STOP;
    public static final ForgeConfigSpec.ConfigValue<String> DRONE_PAD_MODE_NEXT;
    public static final ForgeConfigSpec.ConfigValue<String> DRONE_PAD_MODE_PREV;
    public static final ForgeConfigSpec.ConfigValue<String> DRONE_PAD_GIMBAL_RESET;
    public static final ForgeConfigSpec.ConfigValue<String> DRONE_PAD_BRAKE;
    public static final ForgeConfigSpec.EnumValue<DroneFlightControl.StickMode> DRONE_STICK_MODE;
    public static final ForgeConfigSpec.ConfigValue<String> DRONE_PAD_MOVE_STICK;
    public static final ForgeConfigSpec.ConfigValue<String> DRONE_PAD_LOOK_STICK;
    public static final ForgeConfigSpec.ConfigValue<String> DRONE_PAD_GUID;
    public static final ForgeConfigSpec.BooleanValue DRONE_PAD_INVERT_LOOK_Y;
    public static final ForgeConfigSpec.ConfigValue<String> ACTIVE_CAM_PAD_RECORD;
    public static final ForgeConfigSpec.ConfigValue<String> ACTIVE_CAM_PAD_ESTOP;
    public static final ForgeConfigSpec.ConfigValue<String> ACTIVE_CAM_PAD_MENU;
    public static final ForgeConfigSpec.ConfigValue<String> ACTIVE_CAM_PAD_PLAY;
    public static final ForgeConfigSpec.ConfigValue<String> ACTIVE_CAM_PAD_STOP;
    public static final ForgeConfigSpec.ConfigValue<String> ACTIVE_CAM_PAD_MOVE_STICK;
    public static final ForgeConfigSpec.ConfigValue<String> ACTIVE_CAM_PAD_LOOK_STICK;
    public static final ForgeConfigSpec.ConfigValue<String> ACTIVE_CAM_PAD_ZOOM_IN;
    public static final ForgeConfigSpec.ConfigValue<String> ACTIVE_CAM_PAD_ZOOM_OUT;
    public static final ForgeConfigSpec.ConfigValue<String> ACTIVE_CAM_PAD_GUID;
    public static final ForgeConfigSpec.BooleanValue ACTIVE_CAM_PAD_INVERT_LOOK_Y;

    static {
        ForgeConfigSpec.Builder builder = new ForgeConfigSpec.Builder();
        builder.comment("NDI broadcasting (camera rigs and routers).",
                        "On a multiplayer server exactly ONE machine should broadcast, or every",
                        "client publishes a duplicate copy of every camera and renders it again.",
                        "Set this to ALWAYS on the operator's machine and leave everyone else on AUTO.")
                .push("broadcast");
        BROADCAST_MODE = builder
                .comment("AUTO: broadcast only in singleplayer/LAN host. ALWAYS: always broadcast.",
                        "NEVER: receive only.")
                .defineEnum("mode", BroadcastMode.AUTO);
        HANDHELD_BROADCAST = builder
                .comment("Broadcast the handheld camera while it is held.",
                        "Unlike rigs this is named per player, so several players can each carry",
                        "one without clashing — handy for roving operators.")
                .define("handheld", true);
        HANDHELD_RESOLUTION = builder
                .comment("Handheld camera output: 0 540p, 1 720p, 2 1080p, 3 2560x720, 4 5120x1440.")
                .defineInRange("handheldResolution", 1, 0, 4);
        HANDHELD_FPS = builder.comment("Handheld camera frame rate.").defineInRange("handheldFps", 30, 1, 60);
        HANDHELD_LENS = builder
                .comment("Handheld camera lens angle in degrees; the mouse wheel changes it while looking through it.")
                .defineInRange("handheldLens", 60.0, 5.0, 100.0);
        CAMERA_RANGE = builder
                .comment("Distance in blocks from the player beyond which a camera stops sending.",
                        "A rig further away than this renders nothing and its NDI source goes idle;",
                        "it resumes as soon as the player is back in range. Cameras can only see",
                        "sections the player's own render distance has loaded, so a value far past",
                        "that just films fog.")
                .defineInRange("cameraRange", 96, CAMERA_RANGE_MIN, CAMERA_RANGE_MAX);
        CAMERA_RANGE_UNLIMITED = builder
                .comment("Ignore cameraRange: every active camera in the loaded world keeps sending.")
                .define("cameraRangeUnlimited", false);
        builder.pop();

        builder.comment("How much work the mod's own models and screens are for this machine.").push("graphics");
        MODEL_QUALITY = builder
                .comment("Texture detail of the cameras, winches, monitors and other models.",
                        "MEDIUM needs a quarter of the video memory of HIGH, LOW a sixteenth.",
                        "Reload the resource packs (F3+T) after changing it here by hand.")
                .defineEnum("modelQuality", ModelQuality.HIGH);
        LED_PIXELS = builder
                .comment("Draw the single LEDs of every wall, floor and tile, with their gaps and colour stripes.",
                        "Off shows the plain picture instead, which is much lighter to draw.")
                .define("ledPixels", true);
        PROJECTOR_BEAM = builder
                .comment("Show a projector's light in the air between its lens and the wall.")
                .define("projectorBeam", true);
        builder.pop();

        builder.comment("NDI relay through the Minecraft server (no NDI Bridge needed).",
                        "Players who cannot see a source on their own network get its picture",
                        "from the server instead, over the normal game connection.")
                .push("relay");
        RELAY_MODE = builder
                .comment("AUTO: relay only what this machine cannot receive. ALWAYS: prefer the relay.",
                        "OFF: local NDI only.")
                .defineEnum("mode", RelayMode.AUTO);
        RELAY_SHARE = builder
                .comment("Upload this machine's local NDI sources for players who cannot receive them.",
                        "Anyone on the server can then put those sources on a wall, so only enable it",
                        "on a machine whose NDI sources are meant for the show.",
                        "AUTO: only when hosting a LAN world. ALWAYS: share. NEVER: do not share.")
                .defineEnum("share", ShareMode.AUTO);
        builder.pop();

        builder.comment("Drone gamepad bindings. Values are button:N, axis:N, or unbound.",
                        "Sticks are raw axis pairs (x,y) from the calibration wizard, or left/right.")
                .push("drone_pad");
        DRONE_PAD_CLIMB = builder.define("climbTrigger", "axis:5");
        DRONE_PAD_DESCEND = builder.define("descend", "axis:4");
        DRONE_PAD_EXIT = builder.define("exit", "button:1+button:6");
        DRONE_PAD_WAYPOINT = builder.define("waypoint", "button:3");
        DRONE_PAD_MENU = builder.define("menu", "button:7");
        DRONE_PAD_PATH_PLAY = builder.define("pathPlay", "unbound");
        DRONE_PAD_PATH_STOP = builder.define("pathStop", "unbound");
        DRONE_PAD_MODE_NEXT = builder.define("modeNext", "button:5");
        DRONE_PAD_MODE_PREV = builder.define("modePrev", "button:4");
        DRONE_PAD_GIMBAL_RESET = builder.define("gimbalReset", "button:10");
        DRONE_PAD_BRAKE = builder.define("brake", "button:9");
        DRONE_STICK_MODE = builder
                .comment("Stick layout: FPS (LS look, RS move, triggers up/down), FPS_SWAPPED (LS move, RS look), or RC modes MODE_2 (standard DJI), MODE_1, MODE_3, MODE_4.")
                .defineEnum("stickModeV2", DroneFlightControl.StickMode.FPS);
        DRONE_PAD_MOVE_STICK = builder.define("moveStick", "left");
        DRONE_PAD_LOOK_STICK = builder.define("lookStick", "right");
        DRONE_PAD_GUID = builder.define("joystickGuid", "");
        DRONE_PAD_INVERT_LOOK_Y = builder.define("invertLookY", false);
        builder.pop();

        builder.comment("Active Cam / Spidercam gamepad. Separate from drone_pad so both can be bound.")
                .push("active_cam_pad");
        ACTIVE_CAM_PAD_RECORD = builder.define("record", "button:0");
        ACTIVE_CAM_PAD_ESTOP = builder.define("estop", "button:1");
        ACTIVE_CAM_PAD_MENU = builder.define("menu", "button:7");
        ACTIVE_CAM_PAD_PLAY = builder.define("pathPlay", "unbound");
        ACTIVE_CAM_PAD_STOP = builder.define("pathStop", "unbound");
        ACTIVE_CAM_PAD_MOVE_STICK = builder.define("moveStick", "left");
        ACTIVE_CAM_PAD_LOOK_STICK = builder.define("lookStick", "right");
        ACTIVE_CAM_PAD_ZOOM_IN = builder.define("zoomIn", "axis:5");
        ACTIVE_CAM_PAD_ZOOM_OUT = builder.define("zoomOut", "axis:4");
        ACTIVE_CAM_PAD_GUID = builder.define("joystickGuid", "");
        ACTIVE_CAM_PAD_INVERT_LOOK_Y = builder.define("invertLookY", false);
        builder.pop();
        SPEC = builder.build();
    }

    /** Asked while resources load, which may be before the config file has been read. */
    public static ModelQuality modelQuality() {
        return SPEC.isLoaded() ? MODEL_QUALITY.get() : ModelQuality.HIGH;
    }

    private ClientConfig() {
    }
}
