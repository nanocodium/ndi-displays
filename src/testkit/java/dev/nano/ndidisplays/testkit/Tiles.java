package dev.nano.ndidisplays.testkit;

import dev.nano.ndidisplays.ClientConfig;
import dev.nano.ndidisplays.NdiDisplays;
import dev.nano.ndidisplays.block.ProjectorBlock;
import dev.nano.ndidisplays.block.ProjectorBlockEntity;
import dev.nano.ndidisplays.client.ndi.NdiManager;
import dev.nano.ndidisplays.compat.littletiles.LittleTilesSurfaces;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.IntArrayTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.fml.ModList;
import net.minecraftforge.registries.ForgeRegistries;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import java.util.concurrent.atomic.AtomicBoolean;

/** The projector's light on LittleTiles: it must land on what was carved, and nowhere else. */
final class Tiles {

    private static final BlockPos HEAD = Scenarios.HOME.offset(0, 4, -3);
    private static final BlockPos FROM = Scenarios.STAGE.offset(-3, 2, 3);
    private static final BlockPos TO = Scenarios.STAGE.offset(3, 6, 3);
    private static final int GREEN = 5;
    private static final int GRID = 2;

    private Tiles() {
    }

    static void run(Engine e) {
        if (!ModList.get().isLoaded("littletiles")) {
            throw new Scenarios.Skip("LittleTiles is not installed");
        }
        Scenarios.home(e);
        AtomicBoolean on = new AtomicBoolean(true);
        try {
            e.atFrameEnd(() -> {
                ClientConfig.PROJECTOR_BEAM.set(false);
                return null;
            });
            e.server(() -> Scenarios.level(e).setDayTime(18000));
            Scenarios.fill(e, Scenarios.STAGE.offset(-12, 0, 7), Scenarios.STAGE.offset(12, 12, 7),
                    Blocks.WHITE_CONCRETE.defaultBlockState());
            projector(e, "", GREEN);

            Scenarios.fill(e, FROM, TO, Blocks.WHITE_CONCRETE.defaultBlockState());
            double blocks = lit(e, "blocks");
            // The same front, one sixteenth of a block thick.
            double thin = lit(e, "thin", box(0, 0, 0, 16, 16, 1));
            // A second front, flush with the first but in 64 pieces.
            List<int[]> mosaic = new ArrayList<>();
            for (int i = 0; i < 64; i++) {
                int x = i % 8 * 2;
                int y = i / 8 * 2;
                mosaic.add(box(x, y, 0, x + 2, y + 2, 1 + (i + i / 8) % 2 * 3));
            }
            double pieces = lit(e, "mosaic", mosaic.toArray(int[][]::new));
            // Leaning back: both upper front corners moved to the back.
            double slope = lit(e, "slope", new int[]{0, 0, 0, 0, 16, 16, 16,
                    1 << 31 | 1 << 2 | 1 << 14, 16 << 16 | 16});
            double left = lit(e, "half", box(0, 0, 0, 8, 16, 1));
            Testkit.LOG.info("[testkit] tiles: blocks {}, thin {}, mosaic {}, slope {}, half {}",
                    blocks, thin, pieces, slope, left);
            e.check(blocks > 0.05, "the projector does not even light blocks");
            same(e, "a thin panel", thin, blocks, 0.02);
            same(e, "a mosaic", pieces, blocks, 0.02);
            same(e, "half a panel", left, blocks, 0.02);
            // each keeps the light off the underside of the one above
            same(e, "a row of slopes", slope, blocks, 0.06);

            projector(e, "", GRID);
            put(e, FROM, TO, box(0, 0, 0, 16, 16, 1));
            e.server(() -> Scenarios.player(e).teleportTo(Scenarios.level(e), -5.5, -59, 3.5, -40, -10));
            e.ticks(40);
            shot(e).save("tiles-grid");
            // Behind the panel: its back stays dark and its shadow is on the wall.
            e.server(() -> Scenarios.player(e).teleportTo(Scenarios.level(e), 5.5, -59, 13.5, 100, -10));
            e.ticks(40);
            shot(e).save("tiles-behind");
            e.server(() -> Scenarios.player(e).teleportTo(Scenarios.level(e), 0.5, -60, 0.5, 0, 0));

            if (NdiManager.isAvailable()) {
                projector(e, Scenarios.magenta(on), 0);
                e.ticks(160);
                Pixels video = shot(e);
                video.save("tiles-video");
                double spot = Scenarios.spot(video)[0];
                e.check(Math.abs(spot - blocks) < blocks * 0.05,
                        String.format("live video covers %.1f%% of the screen, the pattern %.1f%%", spot * 100, blocks * 100));
            }
            speed(e, blocks);
        } finally {
            on.set(false);
            e.atFrameEnd(() -> {
                ClientConfig.PROJECTOR_BEAM.set(true);
                return null;
            });
            e.server(() -> {
                Scenarios.level(e).setBlock(HEAD, Blocks.AIR.defaultBlockState(), 3);
                Scenarios.level(e).setDayTime(6000);
            });
            Scenarios.home(e);
        }
    }

    private static void same(Engine e, String what, double got, double wanted, double slack) {
        e.check(Math.abs(got - wanted) < wanted * slack,
                String.format("%s catches %.2f%% of the screen, blocks in its place %.2f%%", what, got * 100, wanted * 100));
    }

    /** What a finely carved wall costs: every block 16 x 16 columns of its own depth. */
    private static void speed(Engine e, double blocks) {
        Random random = new Random(3);
        BlockPos from = FROM.offset(-3, -1, 0);
        BlockPos to = TO.offset(3, 2, 0);
        for (BlockPos pos : BlockPos.betweenClosed(from, to)) {
            int[][] relief = new int[256][];
            for (int i = 0; i < 256; i++) {
                relief[i] = box(i % 16, i / 16, 0, i % 16 + 1, i / 16 + 1, 16);
                relief[i][3] = random.nextInt(4); // its front
            }
            put(e, pos.immutable(), pos.immutable(), relief);
        }
        e.ticks(100);
        e.client(() -> {
            long t = System.nanoTime();
            LittleTilesSurfaces surfaces = LittleTilesSurfaces.in(e.mc.level);
            int quads = 0;
            for (BlockPos pos : BlockPos.betweenClosed(from, to)) {
                quads += surfaces.faces(pos).size();
            }
            Testkit.LOG.info("[testkit] tiles: {} quads, unchanged, checked in {} ms", quads, (System.nanoTime() - t) / 1e6);
            e.mc.options.framerateLimit().set(260);
            e.mc.getWindow().setFramerateLimit(260);
        });
        projector(e, "", GREEN);
        e.ticks(70);
        Pixels frame = shot(e);
        frame.save("tiles-relief-lit");
        same(e, "a finely carved wall", frame.dominated(1), blocks, 0.12);
        projector(e, "", GRID);
        double with = pace(e, "with projector");
        shot(e).save("tiles-relief");
        e.server(() -> Scenarios.level(e).setBlock(HEAD, Blocks.AIR.defaultBlockState(), 3));
        double without = pace(e, "without projector");
        Testkit.LOG.info("[testkit] tiles: the projector on a carved wall costs {} ms a frame", with - without);
        e.client(() -> {
            e.mc.options.framerateLimit().set(120);
            e.mc.getWindow().setFramerateLimit(120);
        });
    }

    /** Four seconds of frames: the projector looks at the world again every one and a half. */
    private static double pace(Engine e, String what) {
        e.ticks(60);
        List<Long> times = new ArrayList<>();
        java.util.function.Consumer<TickEvent.RenderTickEvent> clock = event -> {
            if (event.phase == TickEvent.Phase.END) {
                times.add(System.nanoTime());
            }
        };
        MinecraftForge.EVENT_BUS.addListener(EventPriority.NORMAL, false, TickEvent.RenderTickEvent.class, clock);
        Engine.sleep(4000);
        double[] ms = e.client(() -> {
            MinecraftForge.EVENT_BUS.unregister(clock);
            return java.util.stream.IntStream.range(1, times.size())
                    .mapToDouble(i -> (times.get(i) - times.get(i - 1)) / 1e6).sorted().toArray();
        });
        double mean = java.util.Arrays.stream(ms).average().orElse(0);
        Testkit.LOG.info("[testkit] tiles: carved wall {}: {} frames, mean {} ms, worst 1% from {} ms, worst {} ms", what,
                ms.length, mean, ms[ms.length * 99 / 100], ms[ms.length - 1]);
        return mean;
    }

    private static double lit(Engine e, String name, int[]... boxes) {
        if (boxes.length > 0) {
            put(e, FROM, TO, boxes);
        }
        e.ticks(70); // longer than the projector takes to look again
        Pixels frame = shot(e);
        frame.save("tiles-" + name);
        return frame.dominated(1);
    }

    private static Pixels shot(Engine e) {
        return e.atFrameEnd(() -> Pixels.of(e.mc.getMainRenderTarget()));
    }

    /** A zero first: the block has not worked out yet which sides of the box show. */
    private static int[] box(int x0, int y0, int z0, int x1, int y1, int z1) {
        return new int[]{0, x0, y0, z0, x1, y1, z1};
    }

    private static void put(Engine e, BlockPos from, BlockPos to, int[]... boxes) {
        Block block = ForgeRegistries.BLOCKS.getValue(new ResourceLocation("littletiles", "tiles"));
        ListTag list = new ListTag();
        list.add(new IntArrayTag(new int[]{-1}));
        for (int[] box : boxes) {
            list.add(new IntArrayTag(box));
        }
        CompoundTag tiles = new CompoundTag();
        tiles.put("minecraft:white_concrete", list);
        CompoundTag content = new CompoundTag();
        content.put("tiles", tiles);
        CompoundTag tag = new CompoundTag();
        tag.putInt("grid", 16);
        tag.put("content", content);
        e.server(() -> {
            for (BlockPos pos : BlockPos.betweenClosed(from, to)) {
                Scenarios.level(e).setBlock(pos, Blocks.AIR.defaultBlockState(), 3);
                Scenarios.level(e).setBlock(pos, block.defaultBlockState(), 3);
                var be = Scenarios.level(e).getBlockEntity(pos);
                be.load(tag.copy());
                be.setChanged();
                BlockState state = be.getBlockState();
                Scenarios.level(e).sendBlockUpdated(pos, state, state, 3);
            }
        });
    }

    private static void projector(Engine e, String source, int pattern) {
        e.server(() -> {
            Scenarios.level(e).setBlock(HEAD, NdiDisplays.PROJECTOR.get().defaultBlockState()
                    .setValue(ProjectorBlock.FACING, Direction.SOUTH), 3);
            var be = (ProjectorBlockEntity) Scenarios.level(e).getBlockEntity(HEAD);
            be.applyConfig(source, pattern, 0, 0, 34, 16F / 9F, 1, 30, 0, 0, 0, 0, 1, 0, true, false);
            Scenarios.level(e).sendBlockUpdated(HEAD, be.getBlockState(), be.getBlockState(), 3);
        });
    }
}
