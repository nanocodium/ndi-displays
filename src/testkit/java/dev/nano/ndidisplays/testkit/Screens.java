package dev.nano.ndidisplays.testkit;

import dev.nano.ndidisplays.NdiDisplays;
import dev.nano.ndidisplays.block.ProjectionScreenBlock;
import dev.nano.ndidisplays.block.ProjectionScreenBlockEntity;
import dev.nano.ndidisplays.block.ProjectionScreenBlockEntity.Motor;
import dev.nano.ndidisplays.block.ProjectorBlock;
import dev.nano.ndidisplays.block.ProjectorBlockEntity;
import dev.nano.ndidisplays.client.ClientHooks;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

/** Hangs a projection screen in front of a projector and works it with the remote, the way a player would. */
final class Screens {

    private static final BlockPos SCREEN = Scenarios.STAGE.offset(0, 6, 0);
    private static final BlockPos PROJECTOR = Scenarios.HOME.offset(0, 3, -4);
    /** Full travel at this speed takes three seconds and a half. */
    private static final float SPEED = 1.0F;

    private Screens() {
    }

    static void run(Engine e) {
        Scenarios.home(e);
        try {
            e.server(() -> {
                ServerLevel level = level(e);
                level.setDayTime(18000);
                for (int x = -5; x <= 5; x++) {
                    level.setBlock(SCREEN.offset(x, 1, 0), Blocks.SMOOTH_STONE.defaultBlockState(), 3);
                }
                level.setBlock(SCREEN, NdiDisplays.PROJECTION_SCREEN.get().defaultBlockState()
                        .setValue(ProjectionScreenBlock.FACING, Direction.NORTH), 3);
                screen(level).configure(5.0F, 16.0F / 9.0F, 0.6F, SPEED);
                level.setBlock(PROJECTOR.above(), Blocks.SMOOTH_STONE.defaultBlockState(), 3);
                level.setBlock(PROJECTOR, NdiDisplays.PROJECTOR.get().defaultBlockState()
                        .setValue(ProjectorBlock.FACING, Direction.SOUTH).setValue(ProjectorBlock.HANGING, true), 3);
                var projector = (ProjectorBlockEntity) level.getBlockEntity(PROJECTOR);
                projector.applyConfig("", 1, 0, 5.4F, 13.2F, 16F / 9F, 0.5F, 40, 0, 0, 0, 0, 1, 0, true, false);
                level.sendBlockUpdated(PROJECTOR, projector.getBlockState(), projector.getBlockState(), 3);
                var player = Scenarios.player(e);
                player.getAbilities().flying = true;
                player.onUpdateAbilities();
                player.teleportTo(level, 4.6, Scenarios.HOME.getY() + 2.0, 1.0, 28, -10);
            });
            beam(e, false); // it would be measured as part of the picture
            e.ticks(40);
            Pixels up = photo(e, "screen-up");

            // pair by clicking the case, then one press each
            hold(e, false);
            e.server(() -> Scenarios.player(e).teleportTo(level(e), 1.6, Scenarios.HOME.getY() + 3.0, 5.0, 12, -10));
            e.ticks(5);
            e.client(() -> e.mc.gameMode.useItemOn(e.mc.player, InteractionHand.MAIN_HAND,
                    new BlockHitResult(Vec3.atCenterOf(SCREEN), Direction.NORTH, SCREEN, false)));
            e.ticks(5);
            e.check(e.server(() -> dev.nano.ndidisplays.item.ScreenRemoteItem.paired(
                    Scenarios.player(e).getMainHandItem(), level(e)).contains(SCREEN)), "clicking the screen does not pair the remote");
            e.server(() -> Scenarios.player(e).getInventory().clearContent());
            e.server(() -> Scenarios.player(e).teleportTo(level(e), 4.6, Scenarios.HOME.getY() + 2.0, 1.0, 28, -10));
            e.server(() -> screen(level(e)).run(Motor.DOWN));
            e.ticks(35);
            e.server(() -> screen(level(e)).run(Motor.STOP));
            e.ticks(20);
            Pixels half = photo(e, "screen-half");
            float[] at = heights(e);
            e.check(Math.abs(at[0] - at[1]) < 0.02F, "server and client disagree about the cloth: " + at[0] + " and " + at[1]);
            e.check(at[0] > 1.3F && at[0] < 2.3F, "35 ticks at 1 m/s let out " + at[0] + " m");
            float before = at[0];
            e.ticks(20);
            e.check(heights(e)[0] == before, "a stopped screen creeps");

            e.server(() -> screen(level(e)).run(Motor.DOWN));
            float last = before;
            for (int i = 0; i < 25; i++) {
                e.frames(2);
                float now = e.client(() -> clientScreen(e).shownOut());
                e.check(now >= last - 0.004F, "the cloth twitches back from " + last + " to " + now);
                last = now;
            }
            photo(e, "screen-moving");
            e.ticks(60);
            Pixels down = photo(e, "screen-down");
            e.check(e.server(() -> screen(level(e)).isDown() && !screen(level(e)).isMoving()), "the screen does not stop at its limit");
            double a = up.changed(half, 24);
            double b = up.changed(down, 24);
            Testkit.LOG.info("[testkit] screen: half changes {} of the picture, down {}", a, b);
            e.check(a > 0.01 && a < b * 0.8, "the picture does not follow the cloth: " + a + " half way, " + b + " down");

            beam(e, true);
            e.server(() -> Scenarios.player(e).teleportTo(level(e), 5.5, Scenarios.HOME.getY() + 2.5, 13.5, 145, -8));
            e.ticks(30);
            photo(e, "screen-behind");
            e.server(() -> {
                level(e).setDayTime(6000);
                Scenarios.player(e).teleportTo(level(e), 3.9, SCREEN.getY() - 1.6, 6.0, 25, -8);
            });
            e.ticks(30);
            photo(e, "screen-case");

            // a switch
            e.server(() -> level(e).setBlock(SCREEN.above(2), Blocks.STONE.defaultBlockState(), 3));
            e.server(() -> level(e).setBlock(SCREEN.above(), Blocks.REDSTONE_BLOCK.defaultBlockState(), 3));
            e.ticks(5);
            e.server(() -> level(e).setBlock(SCREEN.above(), Blocks.SMOOTH_STONE.defaultBlockState(), 3));
            e.ticks(10);
            e.check(e.server(() -> screen(level(e)).motor() == Motor.UP), "taking the redstone away does not raise the screen");
            e.ticks(90);
            e.check(e.server(() -> screen(level(e)).isUp()), "the screen does not come all the way up");

            // the handset's keys, one press without looking first
            hold(e, true);
            e.ticks(3);
            e.client(() -> e.mc.player.setShiftKeyDown(true));
            e.server(() -> {
                var player = Scenarios.player(e);
                player.setShiftKeyDown(true);
                player.getMainHandItem().use(level(e), player, InteractionHand.MAIN_HAND);
                player.setShiftKeyDown(false);
                e.check(screen(level(e)).motor() == Motor.DOWN && screen(level(e)).isMoving(), "one press does not lower the screen");
            });
            e.client(() -> {
                e.mc.player.setShiftKeyDown(false);
                ClientHooks.openScreenRemote(java.util.List.of(SCREEN, SCREEN.above(50)));
            });
            e.ticks(6);
            photo(e, "screen-remote-menu");
            e.client(() -> e.mc.screen.keyPressed(org.lwjgl.glfw.GLFW.GLFW_KEY_SPACE, 0, 0));
            e.ticks(5);
            e.check(e.server(() -> !screen(level(e)).isMoving() && !screen(level(e)).isUp()), "the remote's stop key does nothing");
            e.client(() -> ClientHooks.openProjectionScreen(SCREEN));
            e.ticks(6);
            photo(e, "screen-menu");
            e.client(() -> e.mc.setScreen(null));

            // on a wall
            e.server(() -> {
                for (int x = -5; x <= 5; x++) {
                    for (int y = 0; y < 8; y++) {
                        level(e).setBlock(new BlockPos(x, Scenarios.STAGE.getY() + y, Scenarios.STAGE.getZ() + 5),
                                Blocks.GRAY_CONCRETE.defaultBlockState(), 3);
                    }
                }
                BlockPos wall = Scenarios.STAGE.offset(0, 6, 4);
                level(e).setBlock(wall, NdiDisplays.PROJECTION_SCREEN.get().defaultBlockState()
                        .setValue(ProjectionScreenBlock.FACING, Direction.NORTH).setValue(ProjectionScreenBlock.HANGING, false), 3);
                level(e).setBlock(SCREEN, Blocks.AIR.defaultBlockState(), 3);
                var screen = (ProjectionScreenBlockEntity) level(e).getBlockEntity(wall);
                screen.configure(4.0F, 16.0F / 9.0F, 1.0F, 2.0F);
                screen.run(Motor.DOWN);
                level(e).setDayTime(18000);
                Scenarios.player(e).teleportTo(level(e), 3.5, Scenarios.HOME.getY() + 2.5, 5.5, 20, -12);
            });
            e.ticks(80);
            photo(e, "screen-on-wall");
        } finally {
            beam(e, true);
            e.client(() -> e.mc.setScreen(null));
            e.server(() -> {
                level(e).setDayTime(6000);
                Scenarios.player(e).getAbilities().flying = false;
                Scenarios.player(e).onUpdateAbilities();
                level(e).setBlock(PROJECTOR, Blocks.AIR.defaultBlockState(), 3);
                level(e).setBlock(PROJECTOR.above(), Blocks.AIR.defaultBlockState(), 3);
            });
            Scenarios.home(e);
        }
    }

    /** Rides a Concert Stage truss, half way down. */
    static void onLift(Engine e) {
        var truss = net.minecraftforge.registries.ForgeRegistries.BLOCKS.getValue(
                new net.minecraft.resources.ResourceLocation("concertstage", "truss_h1_l1"));
        if (truss == null || truss == Blocks.AIR) {
            throw new Scenarios.Skip("Concert Stage is not installed");
        }
        Scenarios.home(e);
        try {
            BlockPos low = Scenarios.STAGE.offset(0, 4, 0);
            e.server(() -> {
                level(e).setBlock(low.above(), truss.defaultBlockState(), 3);
                level(e).setBlock(low, NdiDisplays.PROJECTION_SCREEN.get().defaultBlockState()
                        .setValue(ProjectionScreenBlock.FACING, Direction.NORTH), 3);
                var screen = (ProjectionScreenBlockEntity) level(e).getBlockEntity(low);
                screen.configure(3.0F, 16.0F / 9.0F, 0.2F, 2.0F);
                screen.run(Motor.DOWN);
            });
            e.ticks(50);
            photo(e, "screen-lift-before");
            e.server(() -> {
                Scenarios.lift(e, java.util.List.of(low.above(), low), 4);
                return null;
            });
            e.ticks(40);
            photo(e, "screen-lift-riding");
            long until = System.currentTimeMillis() + 30000;
            while (System.currentTimeMillis() < until
                    && !e.server(() -> level(e).getBlockEntity(low.above(4)) instanceof ProjectionScreenBlockEntity)) {
                e.ticks(10);
            }
            e.ticks(10);
            photo(e, "screen-lift-after");
            e.check(e.server(() -> level(e).getBlockEntity(low.above(4)) instanceof ProjectionScreenBlockEntity s
                    && s.isDown() && s.pictureWidth() == 3.0F), "the screen did not arrive at the top as it was");
        } finally {
            Scenarios.home(e);
        }
    }

    private static void beam(Engine e, boolean on) {
        e.atFrameEnd(() -> {
            dev.nano.ndidisplays.ClientConfig.PROJECTOR_BEAM.set(on);
            return null;
        });
    }

    private static ServerLevel level(Engine e) {
        return e.mc.getSingleplayerServer().overworld();
    }

    private static ProjectionScreenBlockEntity screen(ServerLevel level) {
        return (ProjectionScreenBlockEntity) level.getBlockEntity(SCREEN);
    }

    private static ProjectionScreenBlockEntity clientScreen(Engine e) {
        return (ProjectionScreenBlockEntity) e.mc.level.getBlockEntity(SCREEN);
    }

    /** On the server, and as drawn. */
    private static float[] heights(Engine e) {
        return new float[]{e.server(() -> screen(level(e)).out(0.0F)), e.client(() -> clientScreen(e).shownOut())};
    }

    private static void hold(Engine e, boolean paired) {
        e.server(() -> {
            ItemStack remote = new ItemStack(NdiDisplays.SCREEN_REMOTE_ITEM.get());
            if (paired) {
                dev.nano.ndidisplays.item.ScreenRemoteItem.pair(remote, level(e), SCREEN);
            }
            Scenarios.player(e).setItemInHand(InteractionHand.MAIN_HAND, remote);
        });
    }

    private static Pixels photo(Engine e, String name) {
        Pixels frame = e.atFrameEnd(() -> Pixels.of(e.mc.getMainRenderTarget()));
        frame.save(name);
        return frame;
    }
}
