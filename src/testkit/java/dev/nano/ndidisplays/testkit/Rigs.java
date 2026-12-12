package dev.nano.ndidisplays.testkit;

import dev.nano.ndidisplays.NdiDisplays;
import dev.nano.ndidisplays.block.NdiCameraBlockEntity;
import dev.nano.ndidisplays.client.gui.MountedCameraScreen;
import dev.nano.ndidisplays.item.CameraRemoteItem;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.BlockPos;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import org.lwjgl.glfw.GLFW;

/** Drives a jib and a dolly with the keys a player would use, through the remote. */
final class Rigs {

    private static final BlockPos JIB = Scenarios.STAGE.offset(-6, 0, 4);
    private static final BlockPos DOLLY = Scenarios.STAGE.offset(3, 1, 0);

    private Rigs() {
    }

    static void run(Engine e) {
        try {
            e.server(() -> {
                var level = e.mc.getSingleplayerServer().overworld();
                for (int x = -4; x <= 8; x++) {
                    level.setBlockAndUpdate(DOLLY.below().offset(x, 0, 0),
                            NdiDisplays.CAMERA_TRACK.get().defaultBlockState());
                }
                level.setBlockAndUpdate(DOLLY, NdiDisplays.TRACK_CAMERA.get().defaultBlockState());
                level.setBlockAndUpdate(JIB, NdiDisplays.JIB_CAMERA.get().defaultBlockState());
            });
            e.ticks(20);
            e.client(() -> e.mc.options.hideGui = false);

            open(e, DOLLY);
            Vec3 a = dolly(e);
            e.ticks(20);
            e.check(dolly(e).distanceTo(a) > 0.3, "the dolly does not run by itself");
            tap(e, GLFW.GLFW_KEY_SPACE);
            e.ticks(20);
            a = dolly(e);
            e.ticks(30);
            e.check(dolly(e).distanceTo(a) < 0.02, "the dolly does not stop: " + a + " to " + dolly(e));
            double before = along(e, DOLLY)[0];
            boolean room = before < 6;
            hold(e, room ? GLFW.GLFW_KEY_W : GLFW.GLFW_KEY_S, 60);
            double after = along(e, DOLLY)[0];
            // three seconds at a metre a second
            e.check(Math.abs(Math.abs(after - before) - 3.0) < 0.5 && after > before == room,
                    "held for 3 s, the dolly went from " + before + " to " + after);
            hold(e, room ? GLFW.GLFW_KEY_S : GLFW.GLFW_KEY_W, 60);
            double home = along(e, DOLLY)[0];
            e.check(Math.abs(home - before) < 0.5, "and back, it stood at " + home + " and not " + before);
            hold(e, GLFW.GLFW_KEY_S, 300);
            e.check(along(e, DOLLY)[0] < 0.05, "the dolly does not stop at the rail's end: " + along(e, DOLLY)[0]);
            server(e, DOLLY, true);
            picture(e, "rig-dolly-own-view");
            tap(e, GLFW.GLFW_KEY_V);
            e.ticks(5);
            picture(e, "rig-dolly-lens");
            tap(e, GLFW.GLFW_KEY_V);
            e.check(e.client(() -> e.mc.getCameraEntity() == e.mc.player), "V does not give the player their eyes back");
            a = dolly(e);
            tap(e, GLFW.GLFW_KEY_SPACE);
            e.frames(2);
            e.check(dolly(e).distanceTo(a) < 0.3, "the dolly jumps back into its automatic run");
            e.ticks(80);
            server(e, DOLLY, false);
            e.client(() -> e.mc.setScreen(null));

            open(e, JIB);
            hold(e, GLFW.GLFW_KEY_W, 40);
            double[] low = along(e, JIB);
            hold(e, GLFW.GLFW_KEY_D, 40);
            double[] swung = along(e, JIB);
            e.check(Math.abs(swung[0] - low[0] - 60) < 10, "two seconds of D swung the jib " + (swung[0] - low[0]));
            e.check(Math.abs(swung[1] - low[1]) < 1, "swinging lifted the jib by " + (swung[1] - low[1]));
            hold(e, GLFW.GLFW_KEY_S, 20);
            double down = along(e, JIB)[1] - swung[1];
            e.check(Math.abs(down + 18) < 5, "a second of S moved the jib by " + down);
            double[] still = along(e, JIB);
            e.ticks(40);
            e.check(Math.abs(along(e, JIB)[0] - still[0]) < 0.1, "the jib does not stand still");
            server(e, JIB, true);
            picture(e, "rig-jib-own-view");

            // An operator who vanished with a key down: the server hears nothing more.
            e.client(() -> e.mc.setScreen(null));
            e.server(() -> {
                var level = e.mc.getSingleplayerServer().overworld();
                var jib = (NdiCameraBlockEntity) level.getBlockEntity(JIB);
                jib.drive(true, 0, 20, 30, 0);
                level.sendBlockUpdated(JIB, jib.getBlockState(), jib.getBlockState(), 2);
            });
            e.ticks(60);
            still = along(e, JIB);
            e.ticks(40);
            e.check(Math.abs(along(e, JIB)[0] - still[0]) < 0.1, "the jib turns on without an operator");

            e.client(() -> e.mc.setScreen(new dev.nano.ndidisplays.client.gui.CameraConfigScreen(camera(e, JIB))));
            e.frames(5);
            picture(e, "rig-menu");
        } finally {
            e.client(() -> {
                e.mc.setScreen(null);
                e.mc.options.hideGui = true;
            });
            e.server(() -> {
                var level = e.mc.getSingleplayerServer().overworld();
                level.setBlockAndUpdate(DOLLY, Blocks.AIR.defaultBlockState());
                level.setBlockAndUpdate(JIB, Blocks.AIR.defaultBlockState());
                for (int x = -4; x <= 8; x++) {
                    level.setBlockAndUpdate(DOLLY.below().offset(x, 0, 0), Blocks.AIR.defaultBlockState());
                }
                e.mc.getSingleplayerServer().getPlayerList().getPlayers().get(0).getInventory().clearContent();
            });
        }
    }

    /** Links a remote by clicking the camera with it, then uses it on the air. */
    private static void open(Engine e, BlockPos pos) {
        e.server(() -> {
            var player = e.mc.getSingleplayerServer().getPlayerList().getPlayers().get(0);
            player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(NdiDisplays.CAMERA_REMOTE_ITEM.get()));
            stand(player, pos, 3);
        });
        e.ticks(10);
        e.client(() -> e.mc.gameMode.useItemOn(e.mc.player, InteractionHand.MAIN_HAND, new BlockHitResult(
                pos.getCenter(), net.minecraft.core.Direction.UP, pos, false)));
        e.ticks(10);
        e.check(e.client(() -> pos.equals(CameraRemoteItem.linked(e.mc.player.getMainHandItem(), e.mc.level))),
                "clicking a camera does not link the remote");
        e.server(() -> stand(e.mc.getSingleplayerServer().getPlayerList().getPlayers().get(0), pos, 12));
        e.ticks(10);
        e.client(() -> e.mc.gameMode.useItem(e.mc.player, InteractionHand.MAIN_HAND));
        e.ticks(3);
        e.check(e.client(() -> e.mc.screen instanceof MountedCameraScreen), "the remote opens nothing");
    }

    private static void stand(net.minecraft.server.level.ServerPlayer player, BlockPos pos, int away) {
        player.teleportTo(player.serverLevel(), pos.getX() + 0.5, Scenarios.HOME.getY(), pos.getZ() + 0.5 - away, 0, 0);
    }

    private static void key(Engine e, int key, boolean down) {
        e.client(() -> {
            Screen screen = e.mc.screen;
            int scan = GLFW.glfwGetKeyScancode(key);
            if (down) {
                screen.keyPressed(key, scan, 0);
            } else {
                screen.keyReleased(key, scan, 0);
            }
        });
    }

    private static void tap(Engine e, int key) {
        key(e, key, true);
        e.ticks(1);
        key(e, key, false);
    }

    private static void hold(Engine e, int key, int ticks) {
        key(e, key, true);
        e.ticks(ticks);
        key(e, key, false);
        e.ticks(25);
    }

    private static NdiCameraBlockEntity camera(Engine e, BlockPos pos) {
        return (NdiCameraBlockEntity) e.mc.level.getBlockEntity(pos);
    }

    private static double[] along(Engine e, BlockPos pos) {
        return e.client(() -> camera(e, pos).rigPosition());
    }

    private static Vec3 dolly(Engine e) {
        return e.client(() -> camera(e, DOLLY).getDollyPos(0));
    }

    private static void server(Engine e, BlockPos pos, boolean manual) {
        e.check(e.server(() -> ((NdiCameraBlockEntity) e.mc.getSingleplayerServer().overworld().getBlockEntity(pos))
                .isManual()) == manual, "the server has it " + (manual ? "automatic" : "by hand"));
    }

    private static void picture(Engine e, String name) {
        e.atFrameEnd(() -> Pixels.of(e.mc.getMainRenderTarget())).save(name);
    }
}
