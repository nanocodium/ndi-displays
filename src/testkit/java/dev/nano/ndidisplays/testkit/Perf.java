package dev.nano.ndidisplays.testkit;

import dev.nano.ndidisplays.NdiDisplays;
import dev.nano.ndidisplays.block.ComputerBlockEntity;
import dev.nano.ndidisplays.block.LedPanelBlock;
import dev.nano.ndidisplays.block.LedPanelBlockEntity;
import dev.nano.ndidisplays.block.NdiCameraBlockEntity;
import dev.nano.ndidisplays.block.ProjectorBlock;
import dev.nano.ndidisplays.block.ProjectorBlockEntity;
import dev.nano.ndidisplays.client.ndi.NdiManager;
import dev.nano.ndidisplays.client.ndi.NdiStream;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.EventPriority;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Random;

/**
 * How much each thing costs, as milliseconds per frame with nothing holding the frame rate back.
 * Takes minutes and passes or fails nothing, so it only runs when asked for: {@code --only perf}.
 */
final class Perf {

    private static final long[] TIMES = new long[200_000];
    private static volatile int count = -1;
    private static long last;
    /** Sources kept on air the way a screen keeps them: asked for every frame. */
    private static volatile List<String> watching = List.of();
    private static final StringBuilder TABLE = new StringBuilder();
    private static double empty;

    private Perf() {
    }

    private static void onFrame(TickEvent.RenderTickEvent event) {
        if (event.phase != TickEvent.Phase.START) {
            return;
        }
        for (String name : watching) {
            NdiManager.acquire(name);
        }
        if (timing) {
            graphics();
        }
        long now = System.nanoTime();
        int n = count;
        if (n >= 0 && n < TIMES.length) {
            TIMES[n] = now - last;
            count = n + 1;
            if (now - last > 60_000_000L) {
                Testkit.LOG.info("[testkit] slow frame: {} ms", (now - last) / 1_000_000L);
            }
        }
        last = now;
    }

    static void run(Engine e) {
        if (!NdiManager.isAvailable()) {
            throw new Scenarios.Skip("no NDI runtime");
        }
        Scenarios.home(e);
        city(e);
        MinecraftForge.EVENT_BUS.addListener(EventPriority.HIGHEST, false, TickEvent.RenderTickEvent.class, Perf::onFrame);
        e.client(() -> {
            e.mc.options.renderDistance().set(12);
            e.mc.options.framerateLimit().set(260);
            e.mc.getWindow().setFramerateLimit(260);
        });
        e.ticks(400);
        try {
            empty = measure(e, "nothing", 0);

            projector(e, 0, 0);
            measure(e, "1 projector", 1);
            for (int i = 1; i < 4; i++) {
                projector(e, i * 5 - 10, 0);
            }
            measure(e, "4 projectors", 4);
            reset(e);

            wall(e, "", 1);
            measure(e, "LED wall, 800 panels, pattern", 1);
            reset(e);

            camera(e, 0);
            measure(e, "1 camera, not watched", 1);
            watching = List.of(name(0));
            measure(e, "1 camera, watched", 1);
            List<String> four = new ArrayList<>();
            for (int i = 0; i < 4; i++) {
                camera(e, i);
                four.add(name(i));
            }
            watching = List.copyOf(four);
            measure(e, "4 cameras, watched", 4);
            wall(e, name(0), 0);
            measure(e, "4 cameras + wall showing one", 4);
            projector(e, -10, 0);
            measure(e, "4 cameras + wall + projector", 4);
            watching = List.of();
            reset(e);

            e.server(() -> {
                var drone = NdiDisplays.DRONE.get().create(Scenarios.level(e));
                drone.moveTo(6, -50, 14, 0, 20);
                drone.setNoGravity(true);
                drone.applyConfig("Perf drone", true, 1, 30, 70, 4);
                Scenarios.level(e).addFreshEntity(drone);
            });
            measure(e, "1 live drone, not watched", 1);
            reset(e);

            e.server(() -> Scenarios.player(e).setItemInHand(net.minecraft.world.InteractionHand.OFF_HAND,
                    new ItemStack(NdiDisplays.HANDHELD_CAMERA_ITEM.get())));
            measure(e, "handheld camera, not watched", 1);
            reset(e);

            e.server(() -> {
                BlockPos at = Scenarios.STAGE.offset(0, 0, -3);
                set(e, at, NdiDisplays.COMPUTER.get().defaultBlockState()
                        .setValue(BlockStateProperties.HORIZONTAL_FACING, Direction.NORTH));
                var be = (ComputerBlockEntity) Scenarios.level(e).getBlockEntity(at);
                be.applyComputerConfig("perf", 1, 30, true, false);
                sync(e, be);
            });
            measure(e, "computer on air, not watched", 1);
            reset(e);
        } finally {
            watching = List.of();
            count = -1;
            e.client(() -> {
                e.mc.options.framerateLimit().set(120);
                e.mc.getWindow().setFramerateLimit(120);
            });
            Testkit.LOG.info("[testkit] perf table\n{}", TABLE);
        }
    }

    // ---- the graphics card's own clock, read a few frames later so that nothing waits for it
    private static volatile boolean timing;
    private static final java.util.ArrayDeque<Integer> QUERIES = new java.util.ArrayDeque<>();
    private static double graphicsMs;
    private static int graphicsFrames;

    private static void graphics() {
        if (!QUERIES.isEmpty()) {
            org.lwjgl.opengl.GL15C.glEndQuery(org.lwjgl.opengl.GL33C.GL_TIME_ELAPSED);
        }
        while (QUERIES.size() > 6) {
            int q = QUERIES.poll();
            double ms = org.lwjgl.opengl.GL33C.glGetQueryObjectui64(q, org.lwjgl.opengl.GL15C.GL_QUERY_RESULT) / 1e6;
            org.lwjgl.opengl.GL15C.glDeleteQueries(q);
            if (count >= 0) {
                graphicsMs += ms;
                graphicsFrames++;
            }
        }
        int q = org.lwjgl.opengl.GL15C.glGenQueries();
        org.lwjgl.opengl.GL15C.glBeginQuery(org.lwjgl.opengl.GL33C.GL_TIME_ELAPSED, q);
        QUERIES.add(q);
    }

    static void begin(Engine e) {
        TABLE.setLength(0);
        MinecraftForge.EVENT_BUS.addListener(EventPriority.HIGHEST, false, TickEvent.RenderTickEvent.class, Perf::onFrame);
        e.client(() -> {
            e.mc.options.framerateLimit().set(260);
            e.mc.getWindow().setFramerateLimit(260);
        });
    }

    static void end(Engine e) {
        count = -1;
        e.client(() -> {
            e.mc.options.framerateLimit().set(120);
            e.mc.getWindow().setFramerateLimit(120);
        });
        Testkit.LOG.info("[testkit] perf table\n{}", TABLE);
    }

    private static void row(Engine e, String what) {
        e.ticks(50);
        sample(e, what, 3500);
        e.atFrameEnd(() -> Pixels.of(e.mc.getMainRenderTarget())).save("pperf-" + what.replaceAll("[^a-z0-9A-Z]+", "-"));
    }

    static void sample(Engine e, String what, int millis) {
        graphicsMs = graphicsFrames = 0;
        count = 0;
        Engine.sleep(millis);
        int n = count;
        count = -1;
        long[] times = Arrays.copyOf(TIMES, n);
        double mean = Arrays.stream(times).average().orElse(0) / 1e6;
        Arrays.sort(times);
        double worst = Arrays.stream(times, n - Math.max(1, n / 100), n).average().orElse(0) / 1e6;
        TABLE.append(String.format(Locale.ROOT, "%-46s %6.2f ms %5.0f fps | graphics %5.2f ms | median %5.2f | worst 1%% %6.2f | longest %6.2f%n",
                what, mean, 1000 / mean, graphicsMs / Math.max(1, graphicsFrames), times[n / 2] / 1e6, worst, times[n - 1] / 1e6));
    }

    private static void beams(Engine e, boolean on) {
        e.client(() -> {
            dev.nano.ndidisplays.ClientConfig.PROJECTOR_BEAM.set(on);
            return null;
        });
    }

    private static void aim(Engine e, BlockPos at, Block kind, boolean hung, float yaw, float pitch, float fov, float far) {
        e.server(() -> {
            set(e, at, kind.defaultBlockState().setValue(ProjectorBlock.FACING, Direction.SOUTH).setValue(ProjectorBlock.HANGING, hung));
            var be = (ProjectorBlockEntity) Scenarios.level(e).getBlockEntity(at);
            be.applyConfig("", 1, yaw, pitch, fov, 16F / 9F, 1, far, 0, 0, 0, 0, 1, 0, true, false);
            sync(e, be);
        });
    }

    /** Where projectors could hurt: many of them, long throws, things moving in the light, standing in the beam. */
    static void projectors(Engine e) {
        Scenarios.home(e);
        city(e);
        TABLE.setLength(0);
        MinecraftForge.EVENT_BUS.addListener(EventPriority.HIGHEST, false, TickEvent.RenderTickEvent.class, Perf::onFrame);
        e.client(() -> {
            e.mc.options.renderDistance().set(12);
            e.mc.options.framerateLimit().set(260);
            e.mc.getWindow().setFramerateLimit(260);
        });
        e.server(() -> Scenarios.level(e).setDayTime(18000));
        Block big = NdiDisplays.PROJECTOR.get();
        Block small = NdiDisplays.CLASSROOM_PROJECTOR.get();
        List<ArmorStand> walkers = new ArrayList<>();
        e.ticks(300);
        timing = true;
        try {
            projector(e, 0, 0);
            e.ticks(160); // the first shadow passes and shaders are slow while Java warms up
            reset(e);
            row(e, "nothing");
            projector(e, 0, 0);
            row(e, "1 projector");
            beams(e, false);
            row(e, "1 projector, beam off");
            beams(e, true);
            for (int i = 1; i < 8; i++) {
                aim(e, new BlockPos(i * 4 - 16, -56, 10), big, false, 0, 0, 24, 40);
            }
            row(e, "8 projectors");
            beams(e, false);
            row(e, "8 projectors, beam off");
            beams(e, true);
            e.server(() -> {
                for (int i = 0; i < 12; i++) {
                    ArmorStand stand = EntityType.ARMOR_STAND.create(Scenarios.level(e));
                    stand.setNoGravity(true);
                    stand.moveTo(i * 2 - 11, -57, 18, 0, 0);
                    Scenarios.level(e).addFreshEntity(stand);
                    walkers.add(stand);
                }
            });
            moving = walkers;
            MinecraftForge.EVENT_BUS.register(Mover.class);
            row(e, "8 projectors, 12 things moving in the light");
            moving = List.of();
            e.server(() -> walkers.forEach(w -> w.discard()));
            reset(e);

            for (int i = 0; i < 8; i++) {
                aim(e, new BlockPos(i * 4 - 14, -56, 10), small, false, 0, 0, 24, 40);
            }
            row(e, "8 classroom projectors");
            reset(e);

            for (float far : new float[]{64, 256, 1024}) {
                aim(e, new BlockPos(0, -50, 10), big, false, 0, 2, 40, far);
                row(e, "1 projector over the city, throw " + (int) far);
            }
            aim(e, new BlockPos(0, -50, 10), big, false, 0, 2, 110, 256);
            row(e, "1 projector over the city, 256, wide lens");
            reset(e);

            projector(e, 0, 0);
            e.server(() -> {
                var p = Scenarios.player(e);
                p.getAbilities().flying = true;
                p.onUpdateAbilities();
                p.teleportTo(Scenarios.level(e), 0.4, -56.9, 20, 180, 0);
            });
            row(e, "standing in the beam, looking at the lens");
            for (int i = 1; i < 8; i++) {
                aim(e, new BlockPos(i * 4 - 16, -56, 10), big, false, (16 - i * 4) * -5, 0, 40, 40);
            }
            row(e, "the same with 8 beams crossing");
            for (var q : java.util.List.of(dev.nano.ndidisplays.ClientConfig.Performance.LOW, dev.nano.ndidisplays.ClientConfig.Performance.MEDIUM,
                    dev.nano.ndidisplays.ClientConfig.Performance.HIGH, dev.nano.ndidisplays.ClientConfig.Performance.ULTRA)) {
                e.client(() -> {
                    dev.nano.ndidisplays.ClientConfig.usePerformance(q);
                    return null;
                });
                row(e, "8 beams crossing, mode " + q);
            }
            reset(e);
            row(e, "nothing, again");
        } finally {
            timing = false;
            count = -1;
            moving = List.of();
            beams(e, true);
            e.client(() -> {
                dev.nano.ndidisplays.ClientConfig.usePerformance(dev.nano.ndidisplays.ClientConfig.Performance.CUSTOM);
                e.mc.options.framerateLimit().set(120);
                e.mc.getWindow().setFramerateLimit(120);
            });
            Testkit.LOG.info("[testkit] perf table\n{}", TABLE);
        }
    }

    /** What each kind of gear takes in memory, and whether it is all given back. */
    static void memory(Engine e) {
        Scenarios.home(e);
        TABLE.setLength(0);
        e.ticks(100);
        try {
            long[] first = null;
            memoryRow(e, "nothing yet");
            for (int round = 1; round <= 2; round++) {
                for (int i = 0; i < 8; i++) {
                    aim(e, new BlockPos(i * 4 - 14, -56, 10), NdiDisplays.PROJECTOR.get(),
                            false, 0, 0, 24, 40);
                }
                memoryRow(e, round + ": 8 projectors");
                reset(e);
                wall(e, "", 1);
                memoryRow(e, round + ": LED wall, 800 panels");
                reset(e);
                List<String> names = new ArrayList<>();
                for (int i = 0; i < 4; i++) {
                    camera(e, i);
                    names.add(name(i));
                }
                watching = List.copyOf(names);
                memoryRow(e, round + ": 4 cameras, watched");
                watching = List.of();
                reset(e);
                if (round == 1) {
                    e.client(() -> {
                        e.mc.reloadResourcePacks();
                    });
                    e.ticks(200);
                }
                Engine.sleep(38_000); // capture targets, streams and lights are kept for up to half a minute
                long[] now = memoryRow(e, round + ": all taken down" + (round == 1 ? ", textures reloaded" : ""));
                if (first == null) {
                    first = now;
                } else {
                    e.check(now[0] - first[0] < 60, "Java memory grows: " + first[0] + " MB after one round, " + now[0] + " after " + round);
                    e.check(now[2] - first[2] < 60, "graphics memory grows: " + first[2] + " MB after one round, " + now[2] + " after " + round);
                }
            }
        } finally {
            watching = List.of();
            Testkit.LOG.info("[testkit] memory table\n{}", TABLE);
        }
    }

    /** What the driver says this game has on the card, in MB; 0 where nvidia-smi is missing. */
    private static long graphicsMemory() {
        try {
            Process p = new ProcessBuilder("nvidia-smi", "-q", "-x").redirectErrorStream(true).start();
            String all = new String(p.getInputStream().readAllBytes(), java.nio.charset.StandardCharsets.UTF_8);
            var found = java.util.regex.Pattern.compile("<pid>" + ProcessHandle.current().pid()
                    + "</pid>.*?<used_memory>(\\d+) MiB", java.util.regex.Pattern.DOTALL).matcher(all);
            return found.find() ? Long.parseLong(found.group(1)) : 0;
        } catch (java.io.IOException none) {
            return 0;
        }
    }

    /** @return megabytes of Java objects, of the whole process, and of the graphics card */
    private static long[] memoryRow(Engine e, String what) {
        e.ticks(120);
        long[] mb = new long[4];
        e.client(() -> {
            for (int i = 0; i < 3; i++) {
                System.gc();
            }
            Runtime rt = Runtime.getRuntime();
            mb[0] = rt.totalMemory() - rt.freeMemory() >> 20;
            mb[3] = rt.totalMemory() >> 20;
            org.lwjgl.opengl.GL11C.glFinish();
        });
        mb[2] = graphicsMemory();
        try (var lines = java.nio.file.Files.lines(java.nio.file.Path.of("/proc/self/status"))) {
            mb[1] = lines.filter(l -> l.startsWith("VmRSS")).mapToLong(l -> Long.parseLong(l.replaceAll("\\D", "")) >> 10).findFirst().orElse(0);
        } catch (java.io.IOException notLinux) {
            mb[1] = 0;
        }
        TABLE.append(String.format(Locale.ROOT, "%-44s Java %5d MB of %5d | the rest of the process %5d MB | graphics %5d MB%n", what, mb[0], mb[3], mb[1] - mb[3], mb[2]));
        return mb;
    }

    /** What a single projector costs, taken in turns with an empty scene so that drift shows. */
    static void oneProjector(Engine e) {
        Scenarios.home(e);
        city(e);
        TABLE.setLength(0);
        MinecraftForge.EVENT_BUS.addListener(EventPriority.HIGHEST, false, TickEvent.RenderTickEvent.class, Perf::onFrame);
        e.client(() -> {
            e.mc.options.renderDistance().set(12);
            e.mc.options.framerateLimit().set(260);
            e.mc.getWindow().setFramerateLimit(260);
        });
        e.ticks(200);
        timing = true;
        try {
            for (int round = 1; round <= 2; round++) {
                row(e, "nothing " + round);
                for (float far : new float[]{24, 64, 256}) {
                    aim(e, new BlockPos(0, -56, 10), NdiDisplays.PROJECTOR.get(), false, 0, 0, 24, far);
                    row(e, "throw " + (int) far + " round " + round);
                }
                reset(e);
            }
        } finally {
            timing = false;
            count = -1;
            Testkit.LOG.info("[testkit] perf table\n{}", TABLE);
        }
    }

    private static volatile List<ArmorStand> moving = List.of();

    public static final class Mover {
        @net.minecraftforge.eventbus.api.SubscribeEvent
        public static void onTick(TickEvent.ServerTickEvent event) {
            double t = System.nanoTime() / 1e9;
            for (ArmorStand a : moving) {
                a.setPos(a.getX(), -57 + Math.sin(t + a.getX()), 18 + 2 * Math.cos(t * 1.3 + a.getX()));
            }
        }
    }

    private static double measure(Engine e, String what, int things) {
        e.ticks(100);
        count = 0;
        Engine.sleep(8000);
        int n = count;
        count = -1;
        long[] times = Arrays.copyOf(TIMES, n);
        double mean = Arrays.stream(times).average().orElse(0) / 1e6;
        Arrays.sort(times);
        double worst = Arrays.stream(times, n - Math.max(1, n / 100), n).average().orElse(0) / 1e6;
        TABLE.append(String.format(Locale.ROOT, "%-34s %7.2f ms  %6.0f fps  worst 1%% %7.2f ms  +%.2f ms%n",
                what, mean, 1000 / mean, worst, mean - empty));
        Testkit.LOG.info("[testkit] perf: {}: {} ms, worst 1% {} ms", what, mean, worst);
        e.atFrameEnd(() -> Pixels.of(e.mc.getMainRenderTarget())).save("perf-" + what.replaceAll("[^a-z0-9A-Z]+", "-"));
        return mean;
    }

    /** Something to draw on every side: towers, and people standing about. */
    private static void city(Engine e) {
        Random random = new Random(7);
        Block[] stuff = {Blocks.STONE_BRICKS, Blocks.OAK_LEAVES, Blocks.GLASS, Blocks.OAK_STAIRS, Blocks.OAK_FENCE, Blocks.BOOKSHELF};
        for (int cx = -9; cx <= 9; cx++) {
            int x0 = cx * 10;
            e.server(() -> {
                for (int cz = -9; cz <= 9; cz++) {
                    int z0 = cz * 10;
                    if (Math.abs(x0) < 25 && z0 > -20 && z0 < 35) {
                        continue;
                    }
                    int h = 6 + random.nextInt(18);
                    for (BlockPos pos : BlockPos.betweenClosed(x0, -60, z0, x0 + 5, -60 + h, z0 + 5)) {
                        if (random.nextInt(3) > 0) {
                            Scenarios.level(e).setBlock(pos, stuff[random.nextInt(stuff.length)].defaultBlockState(), 2 | 16);
                        }
                    }
                    if (cz % 2 == 0) {
                        ArmorStand stand = EntityType.ARMOR_STAND.create(Scenarios.level(e));
                        stand.moveTo(x0 + 7.5, -60, z0 + 7.5, random.nextInt(360), 0);
                        Scenarios.level(e).addFreshEntity(stand);
                    }
                }
            });
        }
    }

    private static void reset(Engine e) {
        Scenarios.clear(e);
        e.server(() -> {
            Scenarios.player(e).getInventory().clearContent();
            for (BlockPos pos : BlockPos.betweenClosed(-22, -60, 4, 22, -40, 30)) {
                if (!Scenarios.level(e).getBlockState(pos).isAir()) {
                    Scenarios.level(e).removeBlockEntity(pos);
                    Scenarios.level(e).setBlock(pos, Blocks.AIR.defaultBlockState(), 2 | 16);
                }
            }
            List<net.minecraft.world.entity.Entity> drones = new ArrayList<>();
            Scenarios.level(e).getAllEntities().forEach(drones::add);
            drones.stream().filter(d -> d instanceof dev.nano.ndidisplays.entity.DroneEntity).forEach(d -> d.discard());
        });
        e.ticks(40);
    }

    private static void set(Engine e, BlockPos pos, BlockState state) {
        Scenarios.level(e).setBlock(pos, state, 3);
    }

    private static void sync(Engine e, BlockEntity be) {
        be.setChanged();
        Scenarios.level(e).sendBlockUpdated(be.getBlockPos(), be.getBlockState(), be.getBlockState(), 3);
    }

    private static void projector(Engine e, int x, int z) {
        e.server(() -> {
            if (Scenarios.level(e).getBlockState(new BlockPos(0, -58, 26)).isAir()) {
                for (BlockPos pos : BlockPos.betweenClosed(-20, -60, 26, 20, -46, 26)) {
                    Scenarios.level(e).setBlock(pos, Blocks.WHITE_CONCRETE.defaultBlockState(), 2 | 16);
                }
            }
            BlockPos at = new BlockPos(x, -56, 10 + z);
            set(e, at, NdiDisplays.PROJECTOR.get().defaultBlockState().setValue(ProjectorBlock.FACING, Direction.SOUTH));
            var be = (ProjectorBlockEntity) Scenarios.level(e).getBlockEntity(at);
            be.applyConfig("", 1, 0, 0, 24, 16F / 9F, 1, 40, 0, 0, 0, 0, 1, 0, true, false);
            sync(e, be);
        });
    }

    private static void wall(Engine e, String source, int pattern) {
        e.server(() -> {
            for (BlockPos pos : BlockPos.betweenClosed(-20, -60, 24, 19, -41, 24)) {
                Scenarios.level(e).setBlock(pos, NdiDisplays.LED_PANEL.get().defaultBlockState()
                        .setValue(LedPanelBlock.FACING, Direction.NORTH), 3);
            }
            for (BlockPos pos : BlockPos.betweenClosed(-20, -60, 24, 19, -41, 24)) {
                var be = (LedPanelBlockEntity) Scenarios.level(e).getBlockEntity(pos);
                be.applyConfig(source, be.getPixelsPerBlock(), 1, be.getGamma(), pattern);
                sync(e, be);
            }
        });
    }

    private static String name(int i) {
        return "Perf camera " + i;
    }

    private static void camera(Engine e, int i) {
        e.server(() -> {
            BlockPos at = new BlockPos(-6 + i * 4, -60, 12);
            set(e, at, NdiDisplays.BROADCAST_CAMERA.get().defaultBlockState()
                    .setValue(BlockStateProperties.HORIZONTAL_FACING, i % 2 == 0 ? Direction.NORTH : Direction.SOUTH));
            var be = (NdiCameraBlockEntity) Scenarios.level(e).getBlockEntity(at);
            be.applyConfig(name(i), true, 1, 30, 60, 0, 0, 0, 0, 0);
            sync(e, be);
        });
    }
}
