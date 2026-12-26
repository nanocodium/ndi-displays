package dev.nano.ndidisplays.testkit;

import dev.nano.ndidisplays.NdiDisplays;
import dev.nano.ndidisplays.block.LedBumperBlock;
import dev.nano.ndidisplays.block.LedBumperStrapBlock;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

import java.util.List;

/** The height of an LED bumper under a Concert Stage truss, set by hand, with a wall on it and on a real hoist. */
final class Bumpers {

    private static final BlockPos TRUSS = Scenarios.STAGE.offset(0, 6, 0);
    private static final int UP = 3;

    private Bumpers() {
    }

    static void run(Engine e) {
        Block truss = Show.block("truss_h1_l1");
        Block hoist = Show.block("palan_chaine");
        if (truss == null || hoist == null) {
            throw new Scenarios.Skip("Concert Stage is not installed");
        }
        for (boolean flat : new boolean[]{false, true}) {
            for (Direction facing : Direction.Plane.HORIZONTAL) {
                Scenarios.home(e);
                build(e, truss, facing, flat);
                byHand(e, facing, flat);
            }
        }
        Scenarios.home(e);
        build(e, truss, Direction.NORTH, false);
        wall(e);
        onHoist(e, hoist);
        fromTheWall(e, truss, hoist);
        Scenarios.home(e);
    }

    private static BlockState bar(Direction facing, boolean flat) {
        return NdiDisplays.LED_BUMPER.get().defaultBlockState()
                .setValue(HorizontalDirectionalBlock.FACING, facing).setValue(LedBumperBlock.FLAT, flat);
    }

    /** Three bars side by side under three trusses, as a world saved before had them. */
    private static void build(Engine e, Block truss, Direction facing, boolean flat) {
        e.server(() -> {
            for (int i = -1; i <= 1; i++) {
                level(e).setBlock(at(facing, i, 0), truss.defaultBlockState(), 3);
                level(e).setBlock(at(facing, i, 1), bar(facing, flat), 3);
            }
        });
        e.ticks(4);
        hangs(e, facing, 1, "as placed");
    }

    private static BlockPos at(Direction facing, int along, int down) {
        return TRUSS.relative(facing.getClockWise(), along).below(down);
    }

    private static void byHand(Engine e, Direction facing, boolean flat) {
        String what = facing + (flat ? " flat" : " wall");
        for (int drop = 2; drop <= 4; drop++) {
            click(e, at(facing, 0, drop - 1), false);
            hangs(e, facing, drop, what);
        }
        if (facing == Direction.NORTH) {
            Vec3 middle = at(facing, 0, 2).getCenter();
            Cables.look(e, middle.add(-1.5, -1, -4), middle);
            e.ticks(15);
            Show.photo(e, "bumper-low-" + (flat ? "flat" : "wall"));
        }
        // the straps take the click as well
        click(e, at(facing, 1, 2), true);
        hangs(e, facing, 3, what + ", raised");
        click(e, at(facing, 0, 3), true);
        click(e, at(facing, 0, 2), true);
        hangs(e, facing, 1, what + ", back up");
        click(e, at(facing, 0, 1), true);
        hangs(e, facing, 1, what + ", as high as it goes");
        click(e, at(facing, 0, 1), false);
        click(e, at(facing, 0, 2), false);
        e.server(() -> level(e).destroyBlock(at(facing, 0, 0), false));
        e.ticks(4);
        e.check(e.server(() -> level(e).getBlockState(at(facing, 0, 1)).isAir() && level(e).getBlockState(at(facing, 0, 2)).isAir()
                && !level(e).getBlockState(at(facing, 0, 3)).getValue(LedBumperBlock.CLAMPED)
                && level(e).getBlockState(at(facing, 1, 3)).getValue(LedBumperBlock.CLAMPED)),
                what + ": straps stay behind without their truss");
    }

    private static void wall(Engine e) {
        Direction north = Direction.NORTH;
        click(e, at(north, 0, 1), false);
        click(e, at(north, 0, 2), false);
        e.server(() -> {
            for (int i = -1; i <= 1; i++) {
                level(e).setBlock(at(north, i, 4), NdiDisplays.LED_PANEL.get().defaultBlockState()
                        .setValue(HorizontalDirectionalBlock.FACING, north), 3);
            }
        });
        e.ticks(4);
        click(e, at(north, 0, 3), false);
        hangs(e, north, 3, "with a wall under it, lowered");
        click(e, at(north, 0, 3), true);
        hangs(e, north, 3, "with a wall under it, raised");
        // a broken strap frees its bar only; the click brings the straps back
        e.server(() -> level(e).destroyBlock(at(north, 0, 2), true));
        e.ticks(4);
        e.check(e.server(() -> level(e).getBlockState(at(north, 0, 1)).isAir()
                && !level(e).getBlockState(at(north, 0, 3)).getValue(LedBumperBlock.CLAMPED)), "a broken strap leaves a strap hanging");
        click(e, at(north, 0, 3), false);
        hangs(e, north, 3, "strapped again");
    }

    /** The truss goes up under a chain hoist: straps, bar and wall go with it. */
    private static void onHoist(Engine e, Block hoist) {
        BlockPos motor = TRUSS.above(8);
        String result = e.server(() -> {
            level(e).setBlock(motor.above(), Blocks.SMOOTH_STONE.defaultBlockState(), 3);
            level(e).setBlock(motor, hoist.defaultBlockState(), 3);
            BlockEntity tower = level(e).getBlockEntity(motor);
            tower.getClass().getMethod("arrive", int.class).invoke(tower, reach(tower, TRUSS) * 20);
            return start(e, tower, reach(tower, TRUSS.above(UP)));
        });
        e.ticks(12);
        e.check(e.server(() -> Show.rig(e) != null), "the hoist did not take the truss: " + result);
        e.until("the end of the lift", 60, () -> e.server(() -> Show.rig(e) == null));
        e.ticks(20);
        for (int i = -1; i <= 1; i++) {
            int along = i;
            e.check(e.server(() -> {
                BlockPos t = at(Direction.NORTH, along, 0).above(UP);
                return LedBumperBlock.isTruss(level(e).getBlockState(t)) && strap(level(e).getBlockState(t.below()), true)
                        && strap(level(e).getBlockState(t.below(2)), false)
                        && level(e).getBlockState(t.below(3)).getValue(LedBumperBlock.EXTENDED)
                        && level(e).getBlockState(t.below(4)).is(NdiDisplays.LED_PANEL.get());
            }), "the hoist left something behind in column " + i);
        }
        Vec3 middle = TRUSS.above(UP - 2).getCenter();
        Cables.look(e, middle.add(-2, -1, -6), middle);
        e.ticks(15);
        Show.photo(e, "bumper-on-hoist");
    }

    /** A bar on a finished wall reaches up to the truss; one on a hoist's hook is left to the hoist. */
    private static void fromTheWall(Engine e, Block truss, Block hoist) {
        Scenarios.home(e);
        e.server(() -> {
            for (int i = -1; i <= 1; i++) {
                level(e).setBlock(at(Direction.NORTH, i, 0), truss.defaultBlockState(), 3);
                level(e).setBlock(at(Direction.NORTH, i, 5), NdiDisplays.LED_PANEL.get().defaultBlockState(), 3);
                level(e).setBlock(at(Direction.NORTH, i, 4), bar(Direction.NORTH, false), 3);
            }
        });
        e.ticks(4);
        e.check(e.server(() -> level(e).getBlockState(at(Direction.NORTH, 0, 3)).isAir()), "straps appear unasked");
        click(e, at(Direction.NORTH, 0, 4), false);
        hangs(e, Direction.NORTH, 4, "reached up from the wall");

        Scenarios.home(e);
        BlockPos hook = TRUSS.below(2);
        e.server(() -> {
            level(e).setBlock(TRUSS.above(4), Blocks.SMOOTH_STONE.defaultBlockState(), 3);
            level(e).setBlock(TRUSS.above(3), hoist.defaultBlockState(), 3);
            BlockEntity tower = level(e).getBlockEntity(TRUSS.above(3));
            tower.getClass().getMethod("arrive", int.class).invoke(tower, reach(tower, hook) * 20);
            level(e).setBlock(hook, bar(Direction.NORTH, false), 3);
            level(e).setBlock(hook.above(2), truss.defaultBlockState(), 3);
            return null;
        });
        e.ticks(4);
        click(e, hook, false);
        e.check(e.server(() -> level(e).getBlockState(hook.above()).isAir()
                && !level(e).getBlockState(hook).getValue(LedBumperBlock.CLAMPED)), "a bar on a hoist grew straps");
    }

    private static int reach(BlockEntity tower, BlockPos cell) throws ReflectiveOperationException {
        for (int blocks = (int) Show.call(Show.call(tower, "tower"), "maxLiftBlocks"); blocks >= 0; blocks--) {
            if (Show.cells(tower, blocks).contains(cell)) {
                return blocks;
            }
        }
        throw new Engine.Failure("the hook never reaches " + cell);
    }

    private static String start(Engine e, BlockEntity tower, int blocks) throws ReflectiveOperationException {
        return String.valueOf(Class.forName("com.concertstage.lift.LiftControl")
                .getMethod("start", ServerLevel.class, List.class, int.class, ServerPlayer.class)
                .invoke(null, level(e), List.of(tower), blocks, Scenarios.player(e)));
    }

    private static boolean strap(BlockState state, boolean top) {
        return state.getBlock() instanceof LedBumperStrapBlock && state.getValue(LedBumperStrapBlock.CLAMPED) == top;
    }

    /** All three bars hang {@code drop} cells under the truss, on whole straps, on both sides of the connection. */
    private static void hangs(Engine e, Direction facing, int drop, String when) {
        for (boolean server : new boolean[]{true, false}) {
            for (int i = -1; i <= 1; i++) {
                int along = i;
                java.util.concurrent.Callable<String> look = () -> {
                    var level = server ? level(e) : e.mc.level;
                    BlockState bar = level.getBlockState(at(facing, along, drop));
                    boolean ok = LedBumperBlock.isBumper(bar) && bar.getValue(LedBumperBlock.CLAMPED)
                            && bar.getValue(LedBumperBlock.EXTENDED) == drop > 1
                            && !LedBumperBlock.isBumper(level.getBlockState(at(facing, along, drop + 1)));
                    if (along == 0) {
                        ok &= bar.getValue(LedBumperBlock.JOINED_LEFT) && bar.getValue(LedBumperBlock.JOINED_RIGHT);
                    }
                    for (int d = 1; d < drop; d++) {
                        ok &= strap(level.getBlockState(at(facing, along, d)), d == 1);
                    }
                    return ok ? "" : String.valueOf(bar);
                };
                String wrong = server ? e.server(look) : e.client(look);
                e.check(wrong.isEmpty(), when + ": bar " + i + " does not hang " + drop + " under the truss on the "
                        + (server ? "server" : "client") + ": " + wrong);
            }
        }
    }

    /** A bare-handed right-click, sent by the client like a player's. */
    private static void click(Engine e, BlockPos pos, boolean sneak) {
        e.server(() -> Scenarios.player(e).teleportTo(level(e), pos.getX() + 0.5, pos.getY() - 1, pos.getZ() - 2.5, 0, 0));
        e.client(() -> {
            e.mc.player.getAbilities().flying = true;
            e.mc.player.onUpdateAbilities();
            e.mc.options.keyShift.setDown(sneak);
        });
        e.ticks(5);
        e.client(() -> e.mc.gameMode.useItemOn(e.mc.player, InteractionHand.MAIN_HAND,
                new BlockHitResult(pos.getCenter(), Direction.NORTH, pos, false)));
        e.ticks(5);
        e.client(() -> e.mc.options.keyShift.setDown(false));
        e.ticks(2);
    }

    private static ServerLevel level(Engine e) {
        return Scenarios.level(e);
    }
}
