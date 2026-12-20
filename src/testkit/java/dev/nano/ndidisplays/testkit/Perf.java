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
        long now = System.nanoTime();
        int n = count;
        if (n >= 0 && n < TIMES.length) {
            TIMES[n] = now - last;
            count = n + 1;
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
