package dev.nano.ndidisplays.block;

import dev.nano.ndidisplays.compat.concertstage.CscHoists;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

import java.util.ArrayList;
import java.util.List;

/**
 * Sets how far an {@link LedBumperBlock LED bumper} hangs under its truss. The whole run of joined
 * bar moves together, or not at all. The bar only moves while nothing is in the way, so a wall
 * already hanging on it is never torn off; a bar on top of a finished wall gets its straps up to
 * the truss instead, where it is.
 */
final class BumperDrop {

    /** Longest run looked at, either way from the bar that was clicked. */
    private static final int MAX_RUN = 128;
    /** Half-built columns must not react to each other; {@link #settle} does that once at the end. */
    private static final int QUIET = Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE | Block.UPDATE_SUPPRESS_DROPS;

    private BumperDrop() {
    }

    /** One step of the run at {@code pos}, down or up. @return what to tell the player */
    static Component adjust(ServerLevel level, BlockPos pos, boolean up) {
        List<BlockPos> run = run(level, pos);
        for (BlockPos p : run) {
            if (CscHoists.onHoist(level, p)) {
                return say("on_hoist");
            }
        }
        if (up) {
            return raise(level, pos, run);
        }
        boolean hung = run.stream().anyMatch(p -> level.getBlockState(p).getValue(LedBumperBlock.CLAMPED));
        if (hung && run.stream().allMatch(p -> free(level, p.below()))) {
            return lower(level, pos, run);
        }
        // Not hung yet, or a wall in the way: reach up from where the bar is.
        int strapped = 0;
        for (BlockPos p : run) {
            strapped += strap(level, p) ? 1 : 0;
        }
        if (strapped > 0) {
            click(level, pos);
            return drop(level, run);
        }
        return hung ? say("blocked_below") : say("no_truss", LedBumperBlock.MAX_DROP + 1);
    }

    private static Component lower(ServerLevel level, BlockPos clicked, List<BlockPos> run) {
        for (BlockPos p : run) {
            if (straps(level, p) >= LedBumperBlock.MAX_DROP) {
                return say("lowest", LedBumperBlock.MAX_DROP + 1);
            }
        }
        List<BlockPos> moved = new ArrayList<>();
        for (BlockPos p : run) {
            BlockState bar = level.getBlockState(p);
            level.setBlock(p.below(), bar, QUIET);
            level.setBlock(p, bar.getValue(LedBumperBlock.CLAMPED)
                    ? LedBumperStrapBlock.over(bar, LedBumperBlock.isTruss(level.getBlockState(p.above())))
                    : Blocks.AIR.defaultBlockState(), QUIET);
            moved.add(p.below());
        }
        settle(level, run);
        settle(level, moved);
        click(level, clicked);
        return drop(level, moved);
    }

    private static Component raise(ServerLevel level, BlockPos clicked, List<BlockPos> run) {
        if (run.stream().noneMatch(p -> straps(level, p) > 0)) {
            return say("highest");
        }
        for (BlockPos p : run) {
            if (!level.getBlockState(p.below()).isAir()) {
                return say("wall_below");
            }
            if (straps(level, p) == 0 && !free(level, p.above())) {
                return say("highest");
            }
        }
        List<BlockPos> moved = new ArrayList<>();
        for (BlockPos p : run) {
            level.setBlock(p.above(), level.getBlockState(p), QUIET);
            level.setBlock(p, Blocks.AIR.defaultBlockState(), QUIET);
            moved.add(p.above());
        }
        settle(level, run);
        settle(level, moved);
        click(level, clicked);
        return drop(level, moved);
    }

    /** Straps from the bar at {@code p} up to the truss over it, if there is one with only air between. */
    private static boolean strap(ServerLevel level, BlockPos p) {
        BlockState bar = level.getBlockState(p);
        if (bar.getValue(LedBumperBlock.CLAMPED)) {
            return false;
        }
        int cells = 0;
        while (cells < LedBumperBlock.MAX_DROP && free(level, p.above(cells + 1))) {
            cells++;
        }
        if (cells == 0 || !LedBumperBlock.isTruss(level.getBlockState(p.above(cells + 1)))) {
            return false;
        }
        List<BlockPos> changed = new ArrayList<>(List.of(p));
        for (int i = 1; i <= cells; i++) {
            level.setBlock(p.above(i), LedBumperStrapBlock.over(bar, i == cells), QUIET);
            changed.add(p.above(i));
        }
        settle(level, changed);
        return true;
    }

    /** Strap cells over the bar at {@code p}. */
    private static int straps(ServerLevel level, BlockPos p) {
        BlockState bar = level.getBlockState(p);
        int n = 0;
        while (LedBumperStrapBlock.matches(level.getBlockState(p.above(n + 1)), bar)) {
            n++;
        }
        return n;
    }

    /** The bars joined to the one at {@code pos}, itself included. */
    private static List<BlockPos> run(ServerLevel level, BlockPos pos) {
        BlockState bar = level.getBlockState(pos);
        List<BlockPos> out = new ArrayList<>(List.of(pos));
        Direction side = bar.getValue(LedBumperBlock.FACING).getClockWise();
        for (Direction d : new Direction[]{side, side.getOpposite()}) {
            BlockPos p = pos.relative(d);
            for (int i = 0; i < MAX_RUN && level.isLoaded(p) && LedBumperBlock.sameBar(level.getBlockState(p), bar); i++) {
                out.add(p);
                p = p.relative(d);
            }
        }
        return out;
    }

    private static boolean free(ServerLevel level, BlockPos p) {
        return !level.isOutsideBuildHeight(p) && level.getBlockState(p).isAir();
    }

    /** Lets the changed cells and what touches them take the shape of the finished column. */
    private static void settle(ServerLevel level, List<BlockPos> cells) {
        for (BlockPos p : cells) {
            BlockState now = level.getBlockState(p);
            BlockState shaped = Block.updateFromNeighbourShapes(now, level, p);
            if (shaped != now) {
                level.setBlock(p, shaped, QUIET);
            }
        }
        for (BlockPos p : cells) {
            level.getBlockState(p).updateNeighbourShapes(level, p, Block.UPDATE_CLIENTS);
            level.updateNeighborsAt(p, level.getBlockState(p).getBlock());
        }
    }

    /** The drop in blocks from the truss to the bar's cell; 1 is right under it. */
    private static Component drop(ServerLevel level, List<BlockPos> run) {
        int most = 0;
        for (BlockPos p : run) {
            most = Math.max(most, straps(level, p));
        }
        return say("drop", most + 1);
    }

    private static void click(ServerLevel level, BlockPos pos) {
        level.playSound(null, pos, SoundEvents.CHAIN_PLACE, SoundSource.BLOCKS, 0.8F, 1.0F);
    }

    private static Component say(String key, Object... args) {
        return Component.translatable("message.ndidisplays.led_bumper." + key, args);
    }
}
