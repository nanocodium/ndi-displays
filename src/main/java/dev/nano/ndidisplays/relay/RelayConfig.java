package dev.nano.ndidisplays.relay;

import net.minecraftforge.common.ForgeConfigSpec;

/**
 * Server relay settings ({@code config/ndidisplays-relay.toml}).
 *
 * The relay carries NDI pictures over the Minecraft connection itself, so players who cannot
 * see the source's LAN — or have no NDI runtime at all — still get the picture, with no NDI
 * Bridge and no extra port. The server decides the stream format for everyone.
 */
public final class RelayConfig {

    public static final ForgeConfigSpec SPEC;
    public static final ForgeConfigSpec.BooleanValue ENABLED;
    public static final ForgeConfigSpec.BooleanValue SERVER_NDI;
    public static final ForgeConfigSpec.IntValue MAX_WIDTH;
    public static final ForgeConfigSpec.IntValue FPS;
    public static final ForgeConfigSpec.DoubleValue QUALITY;
    public static final ForgeConfigSpec.BooleanValue AUDIO;

    static {
        ForgeConfigSpec.Builder builder = new ForgeConfigSpec.Builder();
        builder.comment("NDI relay through the Minecraft server (replaces NDI Bridge).",
                        "A wall whose source a player cannot receive locally gets its frames",
                        "from the server instead. The frames come either from the server's own",
                        "NDI receiver (dedicated server on the same LAN as the source, with the",
                        "NDI runtime installed) or from a player who sees the source and has",
                        "relay.share enabled in their client config.")
                .push("relay");
        ENABLED = builder
                .comment("Master switch. Off: every client must receive NDI itself.")
                .define("enabled", true);
        SERVER_NDI = builder
                .comment("Dedicated server only: receive NDI sources on this machine and relay them.",
                        "Needs the NDI runtime installed on the server. Ignored on a singleplayer/LAN",
                        "host, where the hosting player's client already does this job.")
                .define("serverNdi", true);
        MAX_WIDTH = builder
                .comment("Relayed frames are scaled down to this width (pixels). Each viewer costs",
                        "roughly width x fps x 0.1 bytes per second: 960 @ 30 fps is about 1.5 MB/s.")
                .defineInRange("maxWidth", 960, 160, 3840);
        FPS = builder
                .comment("Highest frame rate sent per relayed source.")
                .defineInRange("fps", 30, 1, 60);
        QUALITY = builder
                .comment("JPEG quality, 0.1 to 1.0. Higher is sharper and heavier.")
                .defineInRange("quality", 0.72, 0.1, 1.0);
        AUDIO = builder
                .comment("Relay the sound of a source too, to players with a projector playing it in earshot.",
                        "About 24 KB/s for each of them, and nothing while the source has no sound.")
                .define("audio", true);
        builder.pop();
        SPEC = builder.build();
    }

    private RelayConfig() {
    }

    static boolean enabled() {
        try {
            return ENABLED.get();
        } catch (Throwable notLoaded) {
            return false;
        }
    }

    static int maxWidth() {
        try {
            return MAX_WIDTH.get();
        } catch (Throwable notLoaded) {
            return 960;
        }
    }

    static int fps() {
        try {
            return FPS.get();
        } catch (Throwable notLoaded) {
            return 30;
        }
    }

    static float quality() {
        try {
            return QUALITY.get().floatValue();
        } catch (Throwable notLoaded) {
            return 0.72F;
        }
    }

    static boolean audio() {
        try {
            return AUDIO.get();
        } catch (Throwable notLoaded) {
            return false;
        }
    }

    static boolean serverNdi() {
        try {
            return SERVER_NDI.get();
        } catch (Throwable notLoaded) {
            return false;
        }
    }
}
