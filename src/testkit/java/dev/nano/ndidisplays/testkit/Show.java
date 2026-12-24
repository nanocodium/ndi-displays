package dev.nano.ndidisplays.testkit;

import dev.nano.ndidisplays.NdiDisplays;
import dev.nano.ndidisplays.block.NdiCameraBlockEntity;
import dev.nano.ndidisplays.block.ProjectorBlock;
import dev.nano.ndidisplays.block.ProjectorBlockEntity;
import dev.nano.ndidisplays.client.ndi.NdiManager;
import dev.nano.ndidisplays.client.ndi.NdiStream;
import dev.nano.ndidisplays.compat.concertstage.CscLifts;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.fml.ModList;
import net.minecraftforge.registries.ForgeRegistries;

import java.util.List;

/**
 * Concert Stage and RackWorks at once: both projectors flown on a truss under a real chain hoist, the
 * big one fed by a camera through a BNC cable, and the whole rig taken up and down again.
 */
final class Show {

    private static final BlockPos CAMERA = Scenarios.STAGE.offset(-3, 0, 0);
    private static final BlockPos TRUSS = Scenarios.STAGE.offset(0, 4, 0);
    private static final BlockPos BIG = TRUSS.offset(-1, -1, 0);
    private static final BlockPos SMALL = TRUSS.offset(1, -1, 0);
    private static final int UP = 5;

    private Show() {
    }

    static void run(Engine e) {
        Block hoist = block("palan_chaine");
        Block truss = block("truss_h1_l1");
        if (hoist == null || truss == null || !ModList.get().isLoaded("rackworks")) {
            throw new Scenarios.Skip("needs Concert Stage and RackWorks");
        }
        Item cable = ForgeRegistries.ITEMS.getValue(new ResourceLocation("rackworks", "audio_bnccable"));
        Scenarios.home(e);
        Perf.begin(e);
        try {
            Block[] stripes = {Blocks.RED_CONCRETE, Blocks.YELLOW_CONCRETE, Blocks.LIME_CONCRETE, Blocks.LIGHT_BLUE_CONCRETE};
            e.server(() -> {
                for (int x = -14; x <= 14; x++) {
                    for (int y = 0; y <= 15; y++) {
                        // colours in front of the camera, white where the projectors throw
                        level(e).setBlock(Scenarios.STAGE.offset(x, y, 9), (x < -5 ? stripes[Math.floorMod(x, 4)]
                                : Blocks.WHITE_CONCRETE).defaultBlockState(), 2);
                    }
                }
            });
            view(e);
            Perf.sample(e, "empty stage", 2500);

            BlockPos motor = TRUSS.above(10);
            e.server(() -> {
                level(e).setBlock(motor.above(), Blocks.SMOOTH_STONE.defaultBlockState(), 3);
                level(e).setBlock(motor, hoist.defaultBlockState(), 3);
                BlockEntity tower = level(e).getBlockEntity(motor);
                e.check(tower != null, "the hoist has no block entity");
                int most = (int) call(call(tower, "tower"), "maxLiftBlocks");
                int found = -1;
                for (int blocks = 0; blocks <= most; blocks++) {
                    if (cells(tower, blocks).contains(TRUSS)) {
                        found = blocks;
                    }
                }
                Testkit.LOG.info("[testkit] show: hoist travels {}, starts at {}, hook cells {}; truss is at {}", most,
                        call(tower, "restUnits"), cells(tower, (int) call(tower, "restUnits") / 20), found);
                e.check(found >= 0, "the hook never reaches the truss");
                tower.getClass().getMethod("arrive", int.class).invoke(tower, found * 20);
                for (int x = -1; x <= 1; x++) {
                    level(e).setBlock(TRUSS.offset(x, 0, 0), truss.defaultBlockState(), 3);
                }
                head(e, BIG, NdiDisplays.PROJECTOR.get(), 0, 8, -12);
                head(e, SMALL, NdiDisplays.CLASSROOM_PROJECTOR.get(), 1, -20, -10);
                level(e).setBlock(CAMERA, NdiDisplays.BROADCAST_CAMERA.get().defaultBlockState()
                        .setValue(BlockStateProperties.HORIZONTAL_FACING, Direction.SOUTH), 3);
                ((NdiCameraBlockEntity) level(e).getBlockEntity(CAMERA)).applyConfig("Show cam", true, 35, 5, 60, 0, 0, 0, 0, 0);
                Scenarios.player(e).getInventory().clearContent();
                Scenarios.player(e).setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(cable, 64));
                return null;
            });
            e.ticks(6);
            Cables.click(e, CAMERA, 0, false);
            Cables.click(e, BIG, 0, false);
            e.check(cabled(e, BIG).equals("Show cam"), "the cable brought '" + cabled(e, BIG) + "' to the flown projector");
            view(e);
            if (NdiManager.isAvailable()) {
                e.until("the camera's picture in the projector", 20, () -> {
                    NdiStream s = NdiManager.acquire("Show cam");
                    return s != null && s.hasFrame();
                });
            }
            e.ticks(40);
            photo(e, "show-1-low");
            Perf.sample(e, "rig standing", 2500);

            BlockPos top = ride(e, motor, TRUSS, UP, "up");
            closer(e, UP);
            photo(e, "show-3-cable-high");
            view(e);
            ride(e, motor, top, -UP, "down");
            closer(e, 0);
            photo(e, "show-4-cable-low");

            Cables.click(e, BIG, 0, true);
            e.check(cabled(e, BIG).isEmpty(), "the cable cannot be pulled after the ride");
        } finally {
            Perf.end(e);
            e.client(() -> e.mc.options.keyShift.setDown(false));
            Scenarios.home(e);
        }
    }

    /** One trip of the hoist, looked at on the way. @return where the truss is now */
    private static BlockPos ride(Engine e, BlockPos motor, BlockPos truss, int by, String way) {
        String result = e.server(() -> {
            BlockEntity tower = level(e).getBlockEntity(motor);
            int target = -1;
            for (int blocks = 0; blocks <= (int) call(call(tower, "tower"), "maxLiftBlocks"); blocks++) {
                if (cells(tower, blocks).contains(truss.above(by))) {
                    target = blocks;
                }
            }
            e.check(target >= 0, "the hook does not reach the end of the trip");
            return String.valueOf(Class.forName("com.concertstage.lift.LiftControl")
                    .getMethod("start", ServerLevel.class, List.class, int.class, ServerPlayer.class)
                    .invoke(null, level(e), List.of(tower), target, Scenarios.player(e)));
        });
        Testkit.LOG.info("[testkit] show: going {}: {}", way, result);
        e.ticks(12);
        e.check(e.server(() -> rig(e) != null), "the hoist did not take the truss " + way + ": " + result);
        e.check(e.server(() -> CscLifts.carried(rig(e), NdiDisplays.PROJECTOR.get()).size()
                + CscLifts.carried(rig(e), NdiDisplays.CLASSROOM_PROJECTOR.get()).size()) == 2, "the rig left a projector behind");
        photo(e, "show-2-riding-" + way);
        Perf.sample(e, "rig going " + way, 1500);
        e.until("the end of the trip " + way, 60, () -> e.mc.level != null && e.server(() -> rig(e) == null));
        e.ticks(30);
        BlockPos now = truss.above(by);
        BlockPos big = now.offset(-1, -1, 0);
        BlockPos small = now.offset(1, -1, 0);
        e.check(e.server(() -> level(e).getBlockState(big).is(NdiDisplays.PROJECTOR.get())
                && level(e).getBlockState(small).is(NdiDisplays.CLASSROOM_PROJECTOR.get())), "a projector is missing after going " + way);
        e.check(cabled(e, big).equals("Show cam"), "after going " + way + " the cable brings '" + cabled(e, big) + "'");
        for (boolean server : new boolean[]{true, false}) {
            float[] is = server ? e.server(() -> settings(level(e).getBlockEntity(small))) : e.client(() -> settings(e.mc.level.getBlockEntity(small)));
            e.check(is[0] == 340 && is[1] == -10 && is[2] == 1.2F,
                    "the classroom projector came back changed after going " + way + ": " + java.util.Arrays.toString(is));
        }
        photo(e, "show-2-after-" + way);
        Perf.sample(e, "rig after going " + way, 2500);
        return now;
    }

    private static float[] settings(BlockEntity be) {
        return be instanceof ProjectorBlockEntity p ? new float[]{p.getYaw(), p.getPitch(), p.getPole()} : new float[3];
    }

    private static void head(Engine e, BlockPos at, Block kind, int pattern, float yaw, float pitch) {
        level(e).setBlock(at, kind.defaultBlockState().setValue(ProjectorBlock.FACING, Direction.SOUTH)
                .setValue(ProjectorBlock.HANGING, true), 3);
        var be = (ProjectorBlockEntity) level(e).getBlockEntity(at);
        be.setPole(1.2F);
        be.applyConfig("", pattern, yaw, pitch, 24, 16F / 9F, 1, 40, 0, 0, 0, 0, 1, 0, true, false);
        level(e).sendBlockUpdated(at, be.getBlockState(), be.getBlockState(), 3);
    }

    private static Entity rig(Engine e) {
        for (Entity entity : level(e).getAllEntities()) {
            if (CscLifts.isLift(entity) && !entity.isRemoved()) {
                return entity;
            }
        }
        return null;
    }

    private static String cabled(Engine e, BlockPos pos) {
        return e.server(() -> level(e).getBlockEntity(pos) instanceof ProjectorBlockEntity p ? p.cabled(0) : "(no projector)");
    }

    private static Object call(Object on, String method) throws ReflectiveOperationException {
        return on.getClass().getMethod(method).invoke(on);
    }

    private static List<?> cells(BlockEntity tower, int blocks) throws ReflectiveOperationException {
        Object block = call(tower, "tower");
        return (List<?>) block.getClass().getMethod("attachCells", tower.getClass(), int.class).invoke(block, tower, blocks);
    }

    private static void view(Engine e) {
        Vec3 stage = Vec3.atBottomCenterOf(Scenarios.STAGE);
        Cables.look(e, stage.add(1, 5, -9), stage.add(0, 5, 0));
        e.ticks(10);
    }

    private static void closer(Engine e, int up) {
        Vec3 big = Vec3.atBottomCenterOf(BIG.above(up));
        Cables.look(e, big.add(-1.2, 1.2, -2.2), big.add(0, 0.4, 0));
        e.ticks(10);
    }

    private static void photo(Engine e, String name) {
        e.atFrameEnd(() -> Pixels.of(e.mc.getMainRenderTarget())).save(name);
    }

    private static Block block(String id) {
        Block block = ForgeRegistries.BLOCKS.getValue(new ResourceLocation("concertstage", id));
        return block == null || block == Blocks.AIR ? null : block;
    }

    private static ServerLevel level(Engine e) {
        return Scenarios.level(e);
    }
}
