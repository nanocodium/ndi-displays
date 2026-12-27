package dev.nano.ndidisplays.testkit;

import dev.nano.ndidisplays.NdiDisplays;
import dev.nano.ndidisplays.block.ArchScreenBlock;
import dev.nano.ndidisplays.block.ArchScreenBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

/** The arched screen takes the shape of a real Concert Stage roof, at both ends and in every direction. */
final class Arches {

    private static final BlockPos MIDDLE = Scenarios.STAGE.offset(0, 7, 14);
    private static final int SPAN = 16;
    private static final int RISE = 3;
    private static final int COVER = 9;

    private Arches() {
    }

    static void run(Engine e) {
        Block roof = Show.block("roof_truss");
        if (roof == null) {
            throw new Scenarios.Skip("Concert Stage is not installed");
        }
        try {
            for (Direction along : Direction.Plane.HORIZONTAL) {
                for (int cover : new int[]{COVER, -COVER}) {
                    for (boolean far : new boolean[]{false, true}) {
                        fits(e, roof, along, cover, far);
                    }
                }
            }
            e.client(() -> e.mc.setScreen(null)); // RackWorks greets a new world with a menu
            pictures(e, roof);
        } finally {
            Scenarios.home(e);
        }
    }

    private static ServerLevel level(Engine e) {
        return Scenarios.level(e);
    }

    /** Puts up a roof with the given sheet and returns the foot it stands on. */
    private static BlockPos roof(Engine e, Block roof, Direction along, int cover) {
        BlockPos foot = MIDDLE.relative(along.getOpposite(), SPAN / 2);
        e.server(() -> {
            level(e).setBlock(foot, roof.defaultBlockState(), 3);
            BlockEntity be = level(e).getBlockEntity(foot);
            // an arc (0), its direction, a whole roof, and the width of the sheet
            int flags = along.get2DDataValue() << 2 | 1 << 12 | cover + 128 << 20;
            be.getClass().getMethod("apply", int.class, int.class, int.class).invoke(be, SPAN, RISE * 2, flags);
            return null;
        });
        e.ticks(4);
        return foot;
    }

    private static void clear(Engine e, BlockPos foot, BlockPos mount) {
        e.server(() -> {
            BlockEntity be = level(e).getBlockEntity(foot);
            be.getClass().getMethod("clearCells").invoke(be);
            level(e).setBlock(foot, Blocks.AIR.defaultBlockState(), 3);
            level(e).setBlock(mount, Blocks.AIR.defaultBlockState(), 3);
            return null;
        });
        e.ticks(2);
    }

    /** The side of the roof this end looks to. */
    private static Direction outwards(Direction along, int cover, boolean far) {
        return far == cover > 0 ? along.getClockWise() : along.getCounterClockWise();
    }

    /** Places a screen beside the top of one end, as a player would. */
    private static BlockPos place(Engine e, BlockPos foot, Direction along, int cover, boolean far, Direction facing) {
        BlockPos mount = foot.relative(along, SPAN / 2 - 2).above(RISE - 1)
                .relative(along.getClockWise(), far ? cover : 0)
                .relative(outwards(along, cover, far), 1);
        e.server(() -> {
            BlockState state = NdiDisplays.ARCH_SCREEN.get().defaultBlockState().setValue(ArchScreenBlock.FACING, facing);
            level(e).setBlock(mount, state, 3);
            state.getBlock().setPlacedBy(level(e), mount, state, Scenarios.player(e),
                    new ItemStack(NdiDisplays.ARCH_SCREEN_ITEM.get()));
        });
        e.ticks(4);
        return mount;
    }

    private static void fits(Engine e, Block roof, Direction along, int cover, boolean far) {
        String what = along + ", sheet " + cover + (far ? ", far end" : ", near end");
        BlockPos foot = roof(e, roof, along, cover);
        Direction out = outwards(along, cover, far);
        // put down facing across: the roof decides which way it looks
        BlockPos mount = place(e, foot, along, cover, far, along);
        // what the player's game has after the server's answer
        e.client(() -> {
            if (!(e.mc.level.getBlockEntity(mount) instanceof ArchScreenBlockEntity screen)) {
                e.problem(what + ": no arched screen");
                return;
            }
            e.check(screen.getFacing() == out, what + ": looks " + screen.getFacing() + ", not " + out);
            e.check(screen.getSpan() == SPAN && screen.getRise() == RISE,
                    what + ": took " + screen.getSpan() + " by " + screen.getRise());
            Vec3 middle = Vec3.atCenterOf(mount)
                    .add(Vec3.atLowerCornerOf(screen.getFacing().getCounterClockWise().getNormal()).scale(screen.getSideOffset()))
                    .add(Vec3.atLowerCornerOf(screen.getFacing().getNormal()).scale(screen.getOutOffset()))
                    .add(0, screen.getUpOffset(), 0);
            double truss = 7.75 / 16;
            Vec3 wanted = Vec3.atBottomCenterOf(foot).add(0, truss, 0)
                    .add(Vec3.atLowerCornerOf(along.getNormal()).scale(SPAN / 2.0))
                    .add(Vec3.atLowerCornerOf(along.getClockWise().getNormal()).scale(far ? cover : 0))
                    .add(Vec3.atLowerCornerOf(out.getNormal()).scale(truss + 0.05));
            e.check(middle.distanceTo(wanted) < 0.001, what + ": the arch is at " + middle + ", not " + wanted);
            e.check(screen.getRenderBoundingBox().contains(wanted.add(0, RISE, 0)), what + ": its top is culled");
        });
        clear(e, foot, mount);
    }

    /** Colour bars on the band and on the filled shape, seen from the audience and from the side. */
    private static void pictures(Engine e, Block roof) {
        BlockPos foot = roof(e, roof, Direction.EAST, COVER);
        BlockPos mount = place(e, foot, Direction.EAST, COVER, false, Direction.NORTH);
        Vec3 top = Vec3.atCenterOf(MIDDLE).add(0, 1.5, 0);
        for (boolean filled : new boolean[]{false, true}) {
            e.server(() -> {
                BlockEntity be = level(e).getBlockEntity(mount);
                var tag = be.saveWithoutMetadata();
                tag.putBoolean("Filled", filled);
                be.load(tag);
                be.setChanged();
                level(e).sendBlockUpdated(mount, be.getBlockState(), be.getBlockState(), 3);
            });
            String name = "arch-" + (filled ? "filled" : "band");
            Cables.look(e, top.add(0, -3, -15), top);
            e.ticks(20);
            Pixels front = e.atFrameEnd(() -> Pixels.of(e.mc.getMainRenderTarget()));
            front.save(name + "-front");
            for (int channel = 0; channel < 3; channel++) {
                e.check(front.dominated(channel) > 0.001, name + " does not show its colour bars, channel " + channel);
            }
            Cables.look(e, top.add(-11, 1, -7), top);
            e.ticks(15);
            Show.photo(e, name + "-side");
            steady(e, name, top);
        }
        clear(e, foot, mount);
        icon(e);
    }

    /** From far off, small steps must not make the picture fight with its cabinet or the truss behind it. */
    private static void steady(Engine e, String name, Vec3 top) {
        for (int far : new int[]{30, 60}) {
            double least = 1;
            double most = 0;
            for (int step = 0; step < 6; step++) {
                Cables.look(e, top.add(step * 0.17, -2, -far - step * 0.11), top);
                e.ticks(6);
                Pixels now = e.atFrameEnd(() -> Pixels.of(e.mc.getMainRenderTarget()));
                double shown = now.dominated(0) + now.dominated(1) + now.dominated(2);
                least = Math.min(least, shown);
                most = Math.max(most, shown);
                if (step == 0) {
                    now.save(name + "-from-" + far);
                }
            }
            e.check(least > 0 && least > most * 0.85, String.format("%s flickers from %d blocks: %.5f to %.5f of the view",
                    name, far, least, most));
        }
    }

    /** The item as it is in the hotbar and in the hand. */
    private static void icon(Engine e) {
        int scale = e.client(() -> e.mc.options.guiScale().get());
        try {
            e.client(() -> {
                e.mc.options.hideGui = false;
                e.mc.options.guiScale().set(4);
                e.mc.resizeDisplay();
            });
            e.server(() -> {
                Scenarios.player(e).getInventory().clearContent();
                Scenarios.player(e).getInventory().setItem(Scenarios.player(e).getInventory().selected,
                        new ItemStack(NdiDisplays.ARCH_SCREEN_ITEM.get()));
            });
            e.ticks(20);
            Show.photo(e, "arch-item");
        } finally {
            e.server(() -> Scenarios.player(e).getInventory().clearContent());
            e.client(() -> {
                e.mc.options.hideGui = true;
                e.mc.options.guiScale().set(scale);
                e.mc.resizeDisplay();
            });
        }
    }
}
