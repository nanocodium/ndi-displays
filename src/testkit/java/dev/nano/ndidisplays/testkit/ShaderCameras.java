package dev.nano.ndidisplays.testkit;

import dev.nano.ndidisplays.NdiDisplays;
import dev.nano.ndidisplays.activecam.ActiveCamHeadMode;
import dev.nano.ndidisplays.activecam.ActiveCamMode;
import dev.nano.ndidisplays.block.ActiveCamControllerBlockEntity;
import dev.nano.ndidisplays.block.ComputerBlockEntity;
import dev.nano.ndidisplays.block.NdiCameraBlockEntity;
import dev.nano.ndidisplays.client.CameraFeedManager;
import dev.nano.ndidisplays.client.ndi.NdiManager;
import dev.nano.ndidisplays.client.ndi.NdiStream;
import dev.nano.ndidisplays.client.render.ShaderPackCompat;
import net.minecraft.client.CloudStatus;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.fml.ModList;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Every kind of camera filming at once under a shader pack. A pack blends each frame with the one
 * before it, so the player's frame right after a picture is compared with frames without cameras.
 * {@code -Dndidisplays.testkit.shaderSeconds} makes it longer, {@code shaderNight} lights it with coloured lamps.
 */
final class ShaderCameras {

    private static final int SECONDS = Integer.getInteger("ndidisplays.testkit.shaderSeconds", 20);
    private static final boolean NIGHT = Boolean.getBoolean("ndidisplays.testkit.shaderNight");
    private static final List<String> SOURCES =
            List.of("Shader rig 0", "Shader rig 1", "Shader rig 2", "Shader drone", "Shader active cam", "Shader desk");
    /** World renders for a camera, counted at a stage every one of them passes. */
    private static final AtomicLong PICTURES = new AtomicLong();
    private static boolean listening;

    private ShaderCameras() {
    }

    static void run(Engine e) {
        if (!ModList.get().isLoaded("oculus") || !e.client(ShaderPackCompat::shaderPackActive)) {
            throw new Scenarios.Skip("no Oculus with a shader pack on");
        }
        if ("false".equals(System.getProperty("ndidisplays.shaderCapture")) || !NdiManager.isAvailable()) {
            throw new Scenarios.Skip("cameras are off air here");
        }
        if (!listening) {
            listening = true;
            MinecraftForge.EVENT_BUS.addListener((RenderLevelStageEvent event) -> {
                if (event.getStage() == RenderLevelStageEvent.Stage.AFTER_SKY && CameraFeedManager.isCapturing()) {
                    PICTURES.incrementAndGet();
                }
            });
        }
        Scenarios.home(e);
        var clouds = e.client(() -> e.mc.options.cloudStatus().get());
        e.client(() -> e.mc.options.cloudStatus().set(CloudStatus.OFF));
        try {
            place(e);
            if (NIGHT) {
                e.server(() -> {
                    Scenarios.level(e).setDayTime(18000);
                    var lamps = List.of(Blocks.SEA_LANTERN, Blocks.SHROOMLIGHT, Blocks.VERDANT_FROGLIGHT, Blocks.PEARLESCENT_FROGLIGHT);
                    for (int i = 0; i < lamps.size(); i++) {
                        set(e, Scenarios.STAGE.offset(i * 3 - 5, 0, -3), lamps.get(i).defaultBlockState());
                        set(e, Scenarios.STAGE.offset(i * 3 - 5, 0, -11), lamps.get(i).defaultBlockState());
                    }
                });
            }
            e.ticks(120);
            Pixels still = frame(e);
            still.save("shader-cameras-before");
            double own = 0;
            for (int i = 0; i < 25; i++) {
                e.frames(3);
                own = Math.max(own, pair(e, List.of()).change());
            }
            double fps = rate(e, List.of());
            film(e, "on", SECONDS, still, own, fps);
            // Ordinary pictures in between leave their target behind, and the pack builds itself anew.
            toggle(e, false);
            long end = System.nanoTime() + 5_000_000_000L;
            while (System.nanoTime() < end) {
                watch(e);
            }
            toggle(e, true);
            e.ticks(120);
            film(e, "on-again", Math.max(10, SECONDS / 4), still, own, fps);
        } finally {
            e.client(() -> e.mc.options.cloudStatus().set(clouds));
            e.server(() -> {
                Scenarios.level(e).setDayTime(6000);
                for (int i = 0; i < 4; i++) {
                    set(e, Scenarios.STAGE.offset(i * 3 - 5, 0, -11), Blocks.AIR.defaultBlockState());
                }
            });
            Scenarios.home(e);
            Scenarios.fill(e, Scenarios.HOME.offset(-8, 0, -14), Scenarios.HOME.offset(8, 9, -14),
                    Blocks.AIR.defaultBlockState());
        }
    }

    private static void film(Engine e, String label, int seconds, Pixels still, double own, double fpsBefore) {
        Map<String, Long> seen = new TreeMap<>();
        Map<String, Integer> received = new TreeMap<>();
        Map<String, Double> light = new TreeMap<>();
        // the sources need a moment to find each other
        long warm = System.nanoTime() + 5_000_000_000L;
        while (System.nanoTime() < warm) {
            watch(e);
        }
        long pictures = PICTURES.get();
        long started = System.nanoTime();
        long end = started + seconds * 1_000_000_000L;
        List<Double> after = new ArrayList<>();
        List<Double> between = new ArrayList<>();
        double worst = 0;
        Pixels worstFrame = null;
        float badStep = 0;
        double darkest = 255;
        long look = 0;
        while (System.nanoTime() < end) {
            float step = e.atFrameEnd(() -> {
                SOURCES.forEach(NdiManager::acquire);
                return step();
            });
            if (step < 0 || step > 5) {
                badStep = step;
            }
            if (System.nanoTime() > look) {
                look = System.nanoTime() + 150_000_000L;
                Pair two = pair(e, SOURCES);
                double d = two.change();
                (two.filmed() ? after : between).add(d);
                darkest = Math.min(darkest, brightness(two.second()));
                if (two.filmed() && d > worst) {
                    worst = d;
                    worstFrame = two.second();
                }
                for (String source : SOURCES) {
                    receive(source, seen, received, light, null);
                }
            }
        }
        double took = (System.nanoTime() - started) / 1e9;
        long filmed = PICTURES.get() - pictures;
        double fps = rate(e, SOURCES);
        for (String source : SOURCES) {
            for (int i = 0; i < 40 && !receive(source, seen, received, light, "shader-" + label + "-" + source.replace(' ', '-')); i++) {
                watch(e);
                Engine.sleep(25);
            }
        }
        frame(e).save("shader-cameras-" + label);
        Collections.sort(after);
        Collections.sort(between);
        Testkit.LOG.info("[testkit] shader cameras {}: {} pictures in {} s; from one frame to the next the player's"
                        + " changes by {} without cameras, {} with a picture in between ({} looked at), {} with none ({}); darkest {}; {} fps without cameras, {} with; feeds {} light {}",
                label, filmed, String.format("%.0f", took), f(own), f(middle(after)), after.size(), f(middle(between)),
                between.size(), f(darkest), f(fpsBefore), f(fps), received, light);
        e.check(filmed > took * 6, label + ": only " + filmed + " pictures in " + took + " s");
        e.check(badStep == 0, label + ": a player's frame lasted " + badStep + " s for the pack");
        e.check(darkest > brightness(still) * 0.8, label + ": the player's picture went dark: " + brightness(still) + " to " + darkest);
        if (middle(after) > own + 1.0) {
            worstFrame.save("shader-cameras-" + label + "-ghost");
            e.problem(label + ": a camera's picture shows in the player's next frame: " + f(middle(after)) + ", " + f(own) + " on its own");
        }
        for (String source : SOURCES) {
            e.check(received.getOrDefault(source, 0) > 3, label + ": '" + source + "' sends nothing");
            e.check(light.getOrDefault(source, 0.0) > (NIGHT ? 1 : 15), label + ": '" + source + "' is dark: " + light.get(source));
        }
    }

    /** Three rigs looking at a red wall behind the player, a drone, a cable camera and a computer. */
    private static void place(Engine e) {
        Scenarios.fill(e, Scenarios.HOME.offset(-8, 0, -14), Scenarios.HOME.offset(8, 9, -14),
                Blocks.RED_CONCRETE.defaultBlockState());
        e.server(() -> {
            for (int i = 0; i < 3; i++) {
                BlockPos at = Scenarios.STAGE.offset(i * 3 - 3, 0, 0);
                set(e, at, NdiDisplays.BROADCAST_CAMERA.get().defaultBlockState()
                        .setValue(BlockStateProperties.HORIZONTAL_FACING, Direction.NORTH));
                var rig = (NdiCameraBlockEntity) Scenarios.level(e).getBlockEntity(at);
                rig.applyConfig(SOURCES.get(i), true, 1, 30, 60, 0, 0, 0, 0, 0);
                sync(e, rig);
            }
            var drone = NdiDisplays.DRONE.get().create(Scenarios.level(e));
            drone.moveTo(6, -56, 12, 180, 10);
            drone.setNoGravity(true);
            drone.applyConfig(SOURCES.get(3), true, 1, 30, 70, 4);
            Scenarios.level(e).addFreshEntity(drone);

            BlockPos[] corners = {Scenarios.STAGE.offset(-9, 8, -4), Scenarios.STAGE.offset(9, 8, -4),
                    Scenarios.STAGE.offset(9, 8, 10), Scenarios.STAGE.offset(-9, 8, 10)};
            for (BlockPos corner : corners) {
                set(e, corner, NdiDisplays.CAMERA_WINCH.get().defaultBlockState());
            }
            BlockPos desk = Scenarios.STAGE.offset(-6, 0, 2);
            set(e, desk, NdiDisplays.ACTIVE_CAM_CONTROLLER.get().defaultBlockState());
            var cam = (ActiveCamControllerBlockEntity) Scenarios.level(e).getBlockEntity(desk);
            e.check(cam.bindWinches(corners), "the cable camera takes no winches");
            cam.applyConfig(SOURCES.get(4), true, 1, 30, -56, 4, 4, ActiveCamMode.TWO_D, ActiveCamHeadMode.RECORDED, null);

            BlockPos computer = Scenarios.STAGE.offset(6, 0, 2);
            set(e, computer, NdiDisplays.COMPUTER.get().defaultBlockState()
                    .setValue(BlockStateProperties.HORIZONTAL_FACING, Direction.NORTH));
            var os = (ComputerBlockEntity) Scenarios.level(e).getBlockEntity(computer);
            os.applyComputerConfig(SOURCES.get(5), 1, 30, true, false);
            sync(e, os);
        });
    }

    private static void set(Engine e, BlockPos pos, net.minecraft.world.level.block.state.BlockState state) {
        Scenarios.level(e).setBlock(pos, state, 3);
    }

    private static void sync(Engine e, BlockEntity be) {
        be.setChanged();
        Scenarios.level(e).sendBlockUpdated(be.getBlockPos(), be.getBlockState(), be.getBlockState(), 3);
    }

    private static void watch(Engine e) {
        e.atFrameEnd(() -> {
            SOURCES.forEach(NdiManager::acquire);
            return null;
        });
    }

    private static boolean receive(String source, Map<String, Long> seen, Map<String, Integer> received,
                                   Map<String, Double> light, String save) {
        NdiStream stream = NdiManager.acquire(source);
        if (stream == null) {
            return false;
        }
        long before = seen.getOrDefault(source, 0L);
        try {
            long now = stream.readNewest(save == null ? before : 0L, (bgra, width, height, stride) -> {
                long sum = 0;
                int n = 0;
                for (int y = 0; y < height; y += 9) {
                    for (int x = 0; x < width; x += 9) {
                        int at = bgra.position() + y * stride + x * 4;
                        sum += (bgra.get(at) & 0xFF) + (bgra.get(at + 1) & 0xFF) + (bgra.get(at + 2) & 0xFF);
                        n += 3;
                    }
                }
                light.put(source, Math.round(10.0 * sum / n) / 10.0);
                if (save != null) {
                    var image = new java.awt.image.BufferedImage(width / 2, height / 2, java.awt.image.BufferedImage.TYPE_INT_RGB);
                    for (int y = 0; y < height / 2; y++) {
                        for (int x = 0; x < width / 2; x++) {
                            int at = bgra.position() + y * 2 * stride + x * 8;
                            image.setRGB(x, y, (bgra.get(at + 2) & 0xFF) << 16 | (bgra.get(at + 1) & 0xFF) << 8 | bgra.get(at) & 0xFF);
                        }
                    }
                    javax.imageio.ImageIO.write(image, "png", Engine.artifact(save + ".png").toFile());
                }
            });
            if (now == before && save == null) {
                return false;
            }
            seen.put(source, now);
            received.merge(source, 1, Integer::sum);
            return now != 0;
        } catch (Exception ex) {
            throw new IllegalStateException(ex);
        }
    }

    private static double rate(Engine e, List<String> sources) {
        long t = System.nanoTime();
        for (int i = 0; i < 200; i++) {
            e.atFrameEnd(() -> {
                sources.forEach(NdiManager::acquire);
                return null;
            });
        }
        return 200 / ((System.nanoTime() - t) / 1e9);
    }

    private static void toggle(Engine e, boolean on) {
        e.client(() -> {
            Class.forName("net.irisshaders.iris.Iris").getMethod("toggleShaders", Minecraft.class, boolean.class)
                    .invoke(null, e.mc, on);
            return null;
        });
        e.frames(5);
        e.check(e.client(ShaderPackCompat::shaderPackActive) == on, "the shader pack does not go " + (on ? "on" : "off"));
    }

    /** Two frames in a row, and whether a camera filmed between them. */
    private record Pair(double change, boolean filmed, Pixels second) {
    }

    private static Pair pair(Engine e, List<String> sources) {
        var result = new java.util.concurrent.CompletableFuture<Pair>();
        Pixels[] first = new Pixels[1];
        long[] count = new long[1];
        e.atFrameEnd(() -> {
            sources.forEach(NdiManager::acquire);
            first[0] = Pixels.of(e.mc.getMainRenderTarget());
            count[0] = PICTURES.get();
            // queued from inside a frame: runs at the end of the very next one
            e.nextFrameEnd(() -> {
                try {
                    Pixels second = Pixels.of(e.mc.getMainRenderTarget());
                    result.complete(new Pair(difference(first[0], second), PICTURES.get() != count[0], second));
                } catch (Throwable t) {
                    result.completeExceptionally(t);
                }
            });
            return null;
        });
        return result.join();
    }

    private static float step() throws ReflectiveOperationException {
        Object timer = Class.forName("net.irisshaders.iris.uniforms.SystemTimeUniforms").getField("TIMER").get(null);
        return (Float) timer.getClass().getMethod("getLastFrameTime").invoke(timer);
    }

    private static Pixels frame(Engine e) {
        return e.atFrameEnd(() -> Pixels.of(e.mc.getMainRenderTarget()));
    }

    /** Mean difference of two pictures, 0..255. */
    private static double difference(Pixels a, Pixels b) {
        if (a.abgr.length != b.abgr.length) {
            return 255;
        }
        long sum = 0;
        for (int i = 0; i < a.abgr.length; i++) {
            int p = a.abgr[i];
            int q = b.abgr[i];
            sum += Math.abs((p & 0xFF) - (q & 0xFF)) + Math.abs((p >> 8 & 0xFF) - (q >> 8 & 0xFF))
                    + Math.abs((p >> 16 & 0xFF) - (q >> 16 & 0xFF));
        }
        return sum / 3.0 / a.abgr.length;
    }

    private static double brightness(Pixels frame) {
        long sum = 0;
        for (int p : frame.abgr) {
            sum += (p & 0xFF) + (p >> 8 & 0xFF) + (p >> 16 & 0xFF);
        }
        return sum / 3.0 / frame.abgr.length;
    }

    private static double middle(List<Double> sorted) {
        return sorted.isEmpty() ? 0 : sorted.get(sorted.size() / 2);
    }

    private static String f(double v) {
        return String.format(java.util.Locale.ROOT, "%.2f", v);
    }
}
