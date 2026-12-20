package dev.nano.ndidisplays.client.face;

import com.mojang.blaze3d.vertex.PoseStack;
import dev.nano.ndidisplays.activecam.ActiveCamBounds;
import dev.nano.ndidisplays.activecam.ActiveCamPose;
import dev.nano.ndidisplays.block.ActiveCamControllerBlockEntity;
import dev.nano.ndidisplays.block.ChainHoistBlockEntity;
import dev.nano.ndidisplays.block.KineticWinchBlockEntity;
import dev.nano.ndidisplays.block.NdiCameraBlockEntity;
import dev.nano.ndidisplays.block.NdiRouterBlockEntity;
import dev.nano.ndidisplays.block.SwitcherBlockEntity;
import dev.nano.ndidisplays.client.ActiveCamClientState;
import dev.nano.ndidisplays.client.ActiveCamPilotMode;
import dev.nano.ndidisplays.client.render.ScreenVideo;
import dev.nano.ndidisplays.hoist.HoistStatus;
import dev.nano.ndidisplays.net.ActiveCamActionPacket;
import dev.nano.ndidisplays.net.ChainHoistCommandPacket;
import dev.nano.ndidisplays.net.NetworkHandler;
import dev.nano.ndidisplays.net.SwitcherActionPacket;
import dev.nano.ndidisplays.net.UpdateRouterConfigPacket;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.Mth;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;

import java.util.Locale;

/**
 * The screens and keys on the desks and motors themselves: what they show, and what pressing them
 * does. Every place here is where tools/models puts the part; anything that is not a key falls
 * through to the block's menu.
 */
public final class ControlFaces {

    /** Past this the writing is smaller than a pixel. */
    private static final double SEEN = 28.0;

    private static final int GREEN = 0xFF34D45E;
    private static final int RED = 0xFFF04038;
    private static final int AMBER = 0xFFFFB030;
    private static final int CYAN = 0xFF6FE8FF;
    private static final int WHITE = 0xFFE8EEF2;
    private static final int GREY = 0xFF8A949C;
    private static final int INK = 0xFF06120A;

    private ControlFaces() {
    }

    public static boolean near(BlockEntity be) {
        net.minecraft.client.Camera camera = Minecraft.getInstance().getBlockEntityRenderDispatcher().camera;
        return camera != null && camera.getPosition().distanceToSqr(Vec3.atCenterOf(be.getBlockPos())) < SEEN * SEEN;
    }

    // ------------------------------------------------------------------ pressing

    /** A right click on the block: true when it landed on a key, which has then been pressed. */
    public static boolean press(BlockPos pos) {
        Minecraft mc = Minecraft.getInstance();
        BlockEntity be = mc.level == null ? null : mc.level.getBlockEntity(pos);
        if (be == null || !be.getBlockState().hasProperty(BlockStateProperties.HORIZONTAL_FACING)) {
            return false;
        }
        Direction facing = be.getBlockState().getValue(BlockStateProperties.HORIZONTAL_FACING);
        boolean pressed = be instanceof NdiRouterBlockEntity router ? pressRouter(router, RouterFace.DESK, RouterFace.DESK.keys().aimed(pos, facing))
                : be instanceof SwitcherBlockEntity switcher ? pressSwitcher(switcher, facing)
                : be instanceof ChainHoistBlockEntity hoist ? pressHoist(hoist, facing)
                : be instanceof ActiveCamControllerBlockEntity desk && pressDesk(desk, facing);
        if (pressed) {
            click();
        }
        return pressed;
    }

    public static void click() {
        Minecraft.getInstance().getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK.value(), 1.3F, 0.35F));
    }

    public static void say(Component words) {
        if (Minecraft.getInstance().player != null) {
            Minecraft.getInstance().player.displayClientMessage(words, true);
        }
    }

    private static boolean in(float[] aim, float x, float y, float w, float h) {
        return aim != null && aim[0] >= x && aim[0] <= x + w && aim[1] >= y && aim[1] <= y + h;
    }

    /** {@code aim} is where the player looks on the key face: true when that is a key, which is then pressed. */
    public static boolean pressRouter(NdiRouterBlockEntity router, RouterFace.Layout at, float[] aim) {
        int key = RouterFace.keyAt(at, aim);
        if (key < 0) {
            return false;
        }
        say(RouterFace.press(router, key, source -> NetworkHandler.CHANNEL.sendToServer(new UpdateRouterConfigPacket(
                router.getBlockPos(), router.rackSlot(), router.getOutputName(), source, 0,
                router.getPatternResolution(), router.getPatternFps()))));
        return true;
    }

    // ------------------------------------------------------------------ router

    public static void router(NdiRouterBlockEntity router, PoseStack pose, MultiBufferSource buffers) {
        RouterFace.draw(router, RouterFace.DESK, pose, buffers);
    }

    // ------------------------------------------------------------------ vision switcher

    private static final Face DESKTOP = Face.top(1.48F);
    private static final float KEY = 0.28F;
    private static final float PVW_ROW = 10.25F;
    private static final float PGM_ROW = 9.55F;
    private static final float FX_ROW = 8.55F;
    private static final int BLACK_KEY = 9;
    private static final int AIR_KEY = 9;
    private static final int[] RATES = {10, 20, 40};
    /** The six tipped displays along the back; across from the left edge of the first. */
    private static final Face DISPLAYS = Face.between(new Vector3f(13.75F, 2.045F, 10.09F), new Vector3f(13.75F, 1.535F, 9.44F), 1 / 16.0F);
    private static final float DISPLAY_W = 1.7F;
    private static final float DISPLAY_H = 0.82F;

    private static float keyX(int k) {
        return 2.25F + k * 0.66F;
    }

    private static int rowKey(float[] aim, float row) {
        for (int k = 0; k < 10; k++) {
            if (in(aim, keyX(k) - KEY, row - KEY, KEY * 2, KEY * 2)) {
                return k;
            }
        }
        return -1;
    }

    private static boolean send(SwitcherBlockEntity sw, int op, int index) {
        NetworkHandler.CHANNEL.sendToServer(new SwitcherActionPacket(sw.getBlockPos(), op, index, ""));
        sw.handleAction(op, index, ""); // lit at once; the server's sync confirms
        return true;
    }

    private static boolean pressSwitcher(SwitcherBlockEntity sw, Direction facing) {
        float[] aim = DESKTOP.aimed(sw.getBlockPos(), facing);
        int preview = rowKey(aim, PVW_ROW);
        int program = rowKey(aim, PGM_ROW);
        int effect = rowKey(aim, FX_ROW);
        if (preview >= 0 || program >= 0) {
            int key = Math.max(preview, program);
            if (key < SwitcherBlockEntity.INPUTS || key == BLACK_KEY) {
                send(sw, preview >= 0 ? SwitcherBlockEntity.OP_PREVIEW : SwitcherBlockEntity.OP_PROGRAM,
                        key == BLACK_KEY ? SwitcherBlockEntity.BLACK : key);
            }
            return true;
        }
        if (effect >= 0) {
            if (effect < 3) {
                return send(sw, SwitcherBlockEntity.OP_STYLE, effect);
            }
            if (effect >= 4 && effect < 7) {
                return send(sw, SwitcherBlockEntity.OP_RATE, RATES[effect - 4]);
            }
            return effect == AIR_KEY && send(sw, SwitcherBlockEntity.OP_BROADCAST, sw.isBroadcasting() ? 0 : 1);
        }
        if (in(aim, 9.17F, 9.96F, 0.96F, 0.58F)) {
            return send(sw, SwitcherBlockEntity.OP_CUT, 0);
        }
        if (in(aim, 9.17F, 9.24F, 0.96F, 0.58F) || in(aim, 10.9F, 7.4F, 1.3F, 3.2F)) { // AUTO, and the T-bar
            return send(sw, SwitcherBlockEntity.OP_AUTO, 0);
        }
        if (in(aim, 9.17F, 8.52F, 0.96F, 0.58F)) { // fade to black, and back to what was on before
            if (sw.getProgram() != SwitcherBlockEntity.BLACK) {
                send(sw, SwitcherBlockEntity.OP_PREVIEW, SwitcherBlockEntity.BLACK);
            }
            return send(sw, SwitcherBlockEntity.OP_AUTO, 0);
        }
        return false;
    }

    private static void lit(Face.Pen pen, int k, float row, float size, int colour, String word) {
        pen.box(keyX(k) - KEY, row - KEY, KEY * 2, KEY * 2, colour);
        pen.raise().centred(word, keyX(k), row - size / 2, size, KEY * 2.4F, INK);
    }

    private static String input(int bus) {
        return bus == SwitcherBlockEntity.BLACK ? "BLACK" : "IN " + (bus + 1);
    }

    public static void switcher(SwitcherBlockEntity sw, PoseStack pose, MultiBufferSource buffers) {
        long now = sw.getLevel() == null ? 0 : sw.getLevel().getGameTime();
        boolean moving = sw.transitioning(now);
        Face.Pen keys = DESKTOP.pen(pose, buffers);
        int preview = sw.getPreview() == SwitcherBlockEntity.BLACK ? BLACK_KEY : sw.getPreview();
        int program = sw.getProgram() == SwitcherBlockEntity.BLACK ? BLACK_KEY : sw.getProgram();
        lit(keys, preview, PVW_ROW, 0.3F, GREEN, preview == BLACK_KEY ? "BK" : String.valueOf(preview + 1));
        lit(keys, program, PGM_ROW, 0.3F, RED, program == BLACK_KEY ? "BK" : String.valueOf(program + 1));
        lit(keys, sw.getStyle(), FX_ROW, 0.16F, AMBER, new String[]{"MIX", "DIP", "WIPE"}[sw.getStyle()]);
        for (int i = 0; i < RATES.length; i++) {
            if (RATES[i] == sw.getRateTicks()) {
                lit(keys, 4 + i, FX_ROW, 0.18F, AMBER, new String[]{"0.5", "1.0", "2.0"}[i]);
            }
        }
        if (sw.isBroadcasting()) {
            lit(keys, AIR_KEY, FX_ROW, 0.18F, RED, "AIR");
        }
        if (moving) {
            keys.box(9.17F, 9.24F, 0.96F, 0.58F, RED);
            keys.raise().centred("AUTO", 9.65F, 9.4F, 0.26F, 0.9F, INK);
        }

        Face.Pen glass = DISPLAYS.pen(pose, buffers);
        picture(glass, 0, sw.busSource(sw.getPreview()), GREEN);
        picture(glass, 1, sw.busSource(sw.getProgram()), RED);
        words(glass, 2, "PREVIEW", GREEN, input(sw.getPreview()), RouterFace.brief(sw.busSource(sw.getPreview())));
        words(glass, 3, "PROGRAM", RED, input(sw.getProgram()), RouterFace.brief(sw.busSource(sw.getProgram())));
        words(glass, 4, "EFFECT", AMBER, new String[]{"MIX", "DIP", "WIPE"}[sw.getStyle()],
                String.format(Locale.ROOT, "%.1f s", sw.getRateTicks() / 20.0F));
        words(glass, 5, sw.isBroadcasting() ? "ON AIR" : "OFF AIR", sw.isBroadcasting() ? RED : GREY,
                sw.getHeight() + "p" + sw.getFps(), sw.getName().isBlank() ? "Switcher" : sw.getName());
        if (moving) {
            glass.raise().box(4 * 2.0F + 0.1F, DISPLAY_H - 0.1F, (DISPLAY_W - 0.2F) * sw.transitionProgress(now, 0), 0.05F, AMBER);
        }
    }

    private static void picture(Face.Pen glass, int display, String source, int frame) {
        float x = display * 2.0F;
        glass.box(x, 0.0F, DISPLAY_W, 0.05F, frame);
        if (!source.isBlank()) {
            int texture = ScreenVideo.textureId(source);
            if (texture != 0) {
                glass.video(texture, ScreenVideo.aspect(source, 16 / 9.0F), x + 0.05F, 0.07F, DISPLAY_W - 0.1F, DISPLAY_H - 0.1F);
            }
        }
    }

    private static void words(Face.Pen glass, int display, String title, int colour, String big, String small) {
        float x = display * 2.0F + 0.1F;
        glass.text(title, x, 0.08F, 0.12F, DISPLAY_W - 0.2F, colour);
        glass.text(big, x, 0.28F, 0.22F, DISPLAY_W - 0.2F, WHITE);
        glass.text(small, x, 0.6F, 0.12F, DISPLAY_W - 0.2F, GREY);
    }

    // ------------------------------------------------------------------ chain hoist and winches

    private static final Face HOIST_KEYS = Face.front(3.84F);
    private static final Face HOIST_SCREEN = Face.front(3.98F);

    private static boolean pressHoist(ChainHoistBlockEntity hoist, Direction facing) {
        float[] aim = HOIST_KEYS.aimed(hoist.getBlockPos(), facing);
        for (int k = 0; aim != null && k < 3; k++) {
            if (Mth.lengthSquared(aim[0] - (6.7F + k * 1.3F), aim[1] - 6.1F) <= 0.5F * 0.5F) {
                NetworkHandler.CHANNEL.sendToServer(ChainHoistCommandPacket.of(hoist.getBlockPos(),
                        new ChainHoistCommandPacket.Action[]{ChainHoistCommandPacket.Action.UP,
                                ChainHoistCommandPacket.Action.STOP, ChainHoistCommandPacket.Action.DOWN}[k]));
                return true;
            }
        }
        return false;
    }

    public static void hoist(ChainHoistBlockEntity hoist, float partialTick, PoseStack pose, MultiBufferSource buffers) {
        if (!near(hoist)) {
            return;
        }
        pose.pushPose();
        Face.turn(pose, hoist.getBlockState().getValue(BlockStateProperties.HORIZONTAL_FACING));
        Face.Pen glass = HOIST_SCREEN.pen(pose, buffers);
        HoistStatus status = hoist.getStatus();
        glass.text(String.format(Locale.ROOT, "%.2f m", hoist.renderChain(partialTick)), 6.4F, 7.2F, 0.42F, 2.2F, CYAN);
        glass.text(hoist.isAttached() ? "LOAD" : "FREE", 8.5F, 7.24F, 0.26F, 1.2F, hoist.isAttached() ? AMBER : GREY);
        glass.text(status == HoistStatus.MOVING_UP ? "UP" : status == HoistStatus.MOVING_DOWN ? "DOWN"
                        : status.isBlocking() ? "CHECK" : status == HoistStatus.STOPPED ? "READY" : "LIMIT",
                8.5F, 7.62F, 0.26F, 1.2F, status.colour());
        if (!hoist.getGroup().isBlank()) {
            glass.text(hoist.getGroup(), 6.4F, 7.72F, 0.2F, 2.0F, GREY);
        }
        pose.popPose();
    }

    private static final Face WINCH_SCREEN = Face.front(5.44F);

    /** The display both winches have: its first line, its second, and the lamp beside it. */
    private static void winchScreen(BlockEntity be, String big, String small, int lamp, PoseStack pose, MultiBufferSource buffers) {
        pose.pushPose();
        Face.turn(pose, be.getBlockState().getValue(BlockStateProperties.HORIZONTAL_FACING));
        Face.Pen glass = WINCH_SCREEN.pen(pose, buffers);
        glass.text(big, 8.92F, 3.45F, 0.38F, 1.6F, CYAN);
        glass.text(small, 8.92F, 3.98F, 0.2F, 1.6F, GREY);
        glass.box(10.85F, 3.4F, 0.26F, 0.26F, lamp);
        pose.popPose();
    }

    public static void winch(KineticWinchBlockEntity winch, float partialTick, PoseStack pose, MultiBufferSource buffers) {
        if (near(winch)) {
            boolean moving = Math.abs(winch.getTargetDrop() - winch.getCurrentDrop()) > 0.01F;
            winchScreen(winch, String.format(Locale.ROOT, "%.2fm", winch.getRenderDrop(partialTick)),
                    "DMX " + winch.getDmxUniverse() + "." + winch.getDmxAddress(), moving ? AMBER : GREEN, pose, buffers);
        }
    }

    /** {@code cable} is the length paid out, or negative without a controller. */
    public static void cameraWinch(BlockEntity winch, double cable, PoseStack pose, MultiBufferSource buffers) {
        if (near(winch)) {
            winchScreen(winch, cable < 0 ? "----" : String.format(Locale.ROOT, "%.1fm", cable),
                    cable < 0 ? "NOT LINKED" : "CABLE CAM", cable < 0 ? AMBER : GREEN, pose, buffers);
        }
    }

    // ------------------------------------------------------------------ cable cam desk

    private static Vector3f tipped(float pivotX, float pivotY, float pivotZ, double degrees, float x, float y, float z) {
        return new Vector3f(x, y, z).rotateX((float) Math.toRadians(degrees)).add(pivotX, pivotY, pivotZ);
    }

    private static final double SLOPE = -Math.toDegrees(Math.atan2(1.6, 11.2));
    /** The sloping top at key height: across = 16 - x, down = 12 - z in the slope's own measure. */
    private static final Face SLOPE_TOP = Face.between(tipped(0, 5.92F, 1.6F, SLOPE, 16, 0.32F, 12),
            tipped(0, 5.92F, 1.6F, SLOPE, 16, 0.32F, 0), 1 / 16.0F);
    /** The flight screen, 11 by 5. */
    private static final Face FLIGHT = Face.between(tipped(8, 8, 11.9F, 14, 5.5F, 3.95F, -0.34F),
            tipped(8, 8, 11.9F, 14, 5.5F, -1.05F, -0.34F), 1 / 16.0F);

    private static boolean pressDesk(ActiveCamControllerBlockEntity desk, Direction facing) {
        float[] aim = SLOPE_TOP.aimed(desk.getBlockPos(), facing);
        if (aim != null && Mth.lengthSquared(aim[0] - 13.1F, aim[1] - 4.8F) <= 1.0F) {
            return act(desk, desk.isEStop() ? ActiveCamActionPacket.Action.CLEAR_ESTOP : ActiveCamActionPacket.Action.ESTOP);
        }
        for (int k = 0; k < 5; k++) {
            if (in(aim, 4.45F + k * 1.5F, 5.0F, 1.1F, 0.8F)) {
                if (!desk.isBound()) {
                    say(Component.translatable("gui.ndidisplays.activecam.not_linked"));
                    return true;
                }
                if (k == 4) {
                    ActiveCamPilotMode.take(desk.getBlockPos());
                    return true;
                }
                return act(desk, switch (k) {
                    case 0 -> ActiveCamActionPacket.Action.RECORD;
                    case 1 -> desk.waypoints().isPlaying() ? ActiveCamActionPacket.Action.PAUSE : ActiveCamActionPacket.Action.PLAY;
                    case 2 -> ActiveCamActionPacket.Action.STOP;
                    default -> ActiveCamActionPacket.Action.LOOP;
                });
            }
        }
        return false;
    }

    private static boolean act(ActiveCamControllerBlockEntity desk, ActiveCamActionPacket.Action action) {
        NetworkHandler.CHANNEL.sendToServer(new ActiveCamActionPacket(desk.getBlockPos(), action));
        return true;
    }

    public static void desk(ActiveCamControllerBlockEntity desk, float partialTick, PoseStack pose, MultiBufferSource buffers) {
        Face.Pen glass = FLIGHT.pen(pose, buffers);
        ActiveCamPose synced = ActiveCamClientState.interpolated(desk.getBlockPos(), partialTick);
        ActiveCamPose cam = synced != null ? synced : desk.pose();
        boolean linked = desk.isBound();
        // from above: the four winches' box, the programmed path and the camera
        float mapX = 4.5F;
        float mapY = 0.4F;
        float mapW = 6.1F;
        float mapH = 4.2F;
        glass.box(mapX, mapY, mapW, mapH, 0xFF10202A);
        glass.raise();
        ActiveCamBounds box = desk.getLevel() == null ? null : desk.bounds(desk.getLevel());
        if (box != null) {
            double across = Math.max(1, box.maxX - box.minX);
            double deep = Math.max(1, box.maxZ - box.minZ);
            double scale = Math.min((mapW - 0.8) / across, (mapH - 0.8) / deep);
            java.util.function.BiConsumer<Vec3, float[]> place = (at, out) -> {
                out[0] = (float) (mapX + mapW / 2 + (at.x - (box.minX + box.maxX) / 2) * scale);
                out[1] = (float) (mapY + mapH / 2 + (at.z - (box.minZ + box.maxZ) / 2) * scale);
            };
            float[] p = new float[2];
            for (Vec3 drum : box.drums) {
                place.accept(drum, p);
                glass.box(p[0] - 0.12F, p[1] - 0.12F, 0.24F, 0.24F, CYAN);
            }
            for (var point : desk.waypoints().points()) {
                place.accept(point.pos, p);
                glass.box(p[0] - 0.07F, p[1] - 0.07F, 0.14F, 0.14F, GREEN);
            }
            glass.raise();
            place.accept(cam.position(), p);
            glass.box(Mth.clamp(p[0], mapX + 0.2F, mapX + mapW - 0.2F) - 0.16F,
                    Mth.clamp(p[1], mapY + 0.2F, mapY + mapH - 0.2F) - 0.16F, 0.32F, 0.32F, AMBER);
        } else {
            glass.centred("NO WINCHES", mapX + mapW / 2, mapY + mapH / 2 - 0.2F, 0.4F, mapW, GREY);
        }
        double speed = Math.sqrt(cam.vx * cam.vx + cam.vy * cam.vy + cam.vz * cam.vz);
        String state = desk.isEStop() ? "E-STOP" : !linked ? "NOT LINKED" : desk.waypoints().isPlaying() ? "PLAYING"
                : desk.getOperatorId() != null ? "FLYING" : "READY";
        glass.text("CABLE CAM", 0.4F, 0.45F, 0.45F, 3.9F, CYAN);
        glass.text(state, 0.4F, 1.25F, 0.4F, 3.9F, desk.isEStop() ? RED : linked ? GREEN : AMBER);
        glass.text(linked ? String.format(Locale.ROOT, "H %.1f m", cam.y - desk.getBlockPos().getY()) : "H --", 0.4F, 2.05F, 0.4F, 3.9F, WHITE);
        glass.text(String.format(Locale.ROOT, "V %.1f m/s", speed), 0.4F, 2.75F, 0.4F, 3.9F, WHITE);
        glass.text(desk.waypoints().size() + " pts " + desk.waypoints().mode().name(), 0.4F, 3.45F, 0.34F, 3.9F, GREY);
        glass.text(desk.isLive() ? "ON AIR" : "OFF AIR", 0.4F, 4.1F, 0.34F, 3.9F, desk.isLive() ? RED : GREY);
    }

    // ------------------------------------------------------------------ camera rigs

    private static Face rig(float x, float y, float z, float w, float h) {
        return Face.between(new Vector3f(x + w / 2, y + h / 2, z), new Vector3f(x + w / 2, y - h / 2, z), 0.01F);
    }

    private static final Face FINDER = rig(26.0F, 135.9F, -27.78F, 15.6F, 9.0F);
    private static final Face JIB_SCREEN = rig(0, 69.5F, -11.37F, 10.0F, 6.4F);
    private static final Face DOLLY_SCREEN = rig(0, 23.6F, -29.57F, 14.0F, 8.0F);
    /** The viewfinder takes the camera's own feed off the network, so only for someone standing at it. */
    private static final double FINDER_SEEN = 7.0;

    public static void finder(NdiCameraBlockEntity camera, PoseStack pose, MultiBufferSource buffers) {
        if (!near(camera)) {
            return;
        }
        Face.Pen glass = FINDER.pen(pose, buffers);
        if (!camera.isActive()) {
            glass.centred("STANDBY", 7.8F, 3.8F, 1.2F, 15, GREY);
            return;
        }
        String source = camera.getEffectiveSourceName();
        boolean close = dev.nano.ndidisplays.client.render.ObjPartMesh.distanceSq(camera.getBlockPos()) < FINDER_SEEN * FINDER_SEEN;
        int texture = close ? ScreenVideo.textureId(source) : 0;
        if (texture != 0) {
            glass.video(texture, ScreenVideo.aspect(source, 16 / 9.0F), 0.2F, 0.2F, 15.2F, 8.6F);
        }
        glass.raise().box(0.9F, 0.9F, 0.7F, 0.7F, RED);
        glass.text("REC", 1.9F, 0.9F, 0.7F, 5, WHITE);
        glass.text(camera.getHeight() + "p" + camera.getFps(), 11.4F, 0.9F, 0.7F, 4, WHITE);
    }

    public static void jib(NdiCameraBlockEntity camera, float[] arm, PoseStack pose, MultiBufferSource buffers) {
        if (near(camera)) {
            Face.Pen glass = JIB_SCREEN.pen(pose, buffers);
            glass.text(String.format(Locale.ROOT, "ARM %.1fm", camera.getJibArmLength()), 0.7F, 0.8F, 1.2F, 8.8F, CYAN);
            glass.text(String.format(Locale.ROOT, "SWING %.0f", Mth.wrapDegrees(arm[0])), 0.7F, 2.8F, 1.0F, 8.8F, WHITE);
            glass.text(String.format(Locale.ROOT, "LIFT %.0f", arm[1]), 0.7F, 4.5F, 1.0F, 8.8F, WHITE);
        }
    }

    public static void dolly(NdiCameraBlockEntity camera, Vec3 moved, PoseStack pose, MultiBufferSource buffers) {
        if (near(camera)) {
            Face.Pen glass = DOLLY_SCREEN.pen(pose, buffers);
            glass.text(!camera.isActive() ? "MOCO STOP" : camera.isManual() ? "MOCO HAND" : "MOCO RUN", 0.9F, 0.9F, 1.4F, 12.4F, camera.isActive() ? GREEN : AMBER);
            glass.text(String.format(Locale.ROOT, "X %.2f m", moved.horizontalDistance()), 0.9F, 3.4F, 1.2F, 12.4F, CYAN);
            glass.text(String.format(Locale.ROOT, "PAN %.0f  TILT %.0f", camera.getPan(), camera.getTilt()), 0.9F, 5.6F, 1.0F, 12.4F, WHITE);
        }
    }
}
