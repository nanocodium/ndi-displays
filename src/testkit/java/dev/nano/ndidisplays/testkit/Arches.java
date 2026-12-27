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
        }
        clear(e, foot, mount);
    }
}
