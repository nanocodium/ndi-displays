package dev.nano.ndidisplays.client;

import com.mojang.blaze3d.platform.InputConstants;
import dev.nano.ndidisplays.ClientConfig;
import dev.nano.ndidisplays.NdiDisplays;
import dev.nano.ndidisplays.entity.DroneEntity;
import dev.nano.ndidisplays.entity.DronePhysics;
import dev.nano.ndidisplays.net.DroneActionPacket;
import dev.nano.ndidisplays.net.DroneInputPacket;
import dev.nano.ndidisplays.net.NetworkHandler;
import net.minecraft.client.Camera;
import net.minecraft.client.CameraType;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.MovementInputUpdateEvent;
import net.minecraftforge.client.event.RegisterKeyMappingsEvent;
import net.minecraftforge.client.event.RenderGuiOverlayEvent;
import net.minecraftforge.client.event.RenderHandEvent;
import net.minecraftforge.client.event.ViewportEvent;
import net.minecraftforge.client.gui.overlay.VanillaGuiOverlay;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.lwjgl.glfw.GLFW;

import javax.annotation.Nullable;

/**
 * Remote FPV while standing on the ground holding the drone remote. Keyboard, mouse,
 * and Xbox / PS4 / PS5 / generic pads all drive the 1:1 RC flight controller while the
 * player's body stays stationary on the ground.
 */
public final class DronePilotMode {

    private static DroneFlightControl.FlightMode flightMode = DroneFlightControl.FlightMode.NORMAL;
    @Nullable
    private static DroneEntity activeDrone;
    private static int entryGrace;
    private static float savedYaw;
    private static float savedPitch;
    @Nullable
    private static CameraType savedCameraType;

    private static float capturedForward;
    private static float capturedStrafe;
    private static boolean capturedJump;
    private static boolean capturedShift;

    private DronePilotMode() {
    }

    public static DroneFlightControl.FlightMode flightMode() {
        return flightMode;
    }

    public static void setFlightMode(DroneFlightControl.FlightMode mode) {
        flightMode = mode == null ? DroneFlightControl.FlightMode.NORMAL : mode;
    }

    /** Called when {@link DroneEntity}'s synched pilot UUID updates on the client. */
    public static void onPilotSynced(DroneEntity drone) {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        if (player == null) {
            return;
        }
        if (drone.isPilotedBy(player)) {
            if (activeDrone != drone) {
                savedYaw = player.getYRot();
                savedPitch = player.getXRot();
                savedCameraType = mc.options.getCameraType();
                activeDrone = drone;
                entryGrace = 10;
                player.setYRot(drone.heading());
                player.setXRot(Mth.clamp(drone.gimbalPitch(), DroneEntity.MIN_PITCH, DroneEntity.MAX_PITCH));
                player.yRotO = player.getYRot();
                player.xRotO = player.getXRot();
                mc.options.setCameraType(CameraType.FIRST_PERSON);
            }
        } else if (activeDrone == drone) {
            clearSession(mc);
        }
    }

    private static void clearSession(Minecraft mc) {
        LocalPlayer player = mc.player;
        if (player != null && activeDrone != null) {
            player.setYRot(savedYaw);
            player.setXRot(savedPitch);
            player.yRotO = savedYaw;
            player.xRotO = savedPitch;
        }
        if (savedCameraType != null) {
            mc.options.setCameraType(savedCameraType);
            savedCameraType = null;
        }
        activeDrone = null;
        entryGrace = 0;
        capturedForward = 0.0F;
        capturedStrafe = 0.0F;
        capturedJump = false;
        capturedShift = false;
    }

    public static boolean active() {
        return ridden() != null;
    }

    @Nullable
    public static DroneEntity piloted() {
        return ridden();
    }

    @Nullable
    public static DroneEntity ridden() {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        if (player == null || mc.level == null) {
            if (activeDrone != null) {
                clearSession(mc);
            }
            activeDrone = null;
            return null;
        }
        if (activeDrone != null) {
            if (activeDrone.isRemoved() || activeDrone.level() != mc.level || !activeDrone.isPilotedBy(player)) {
                clearSession(mc);
            } else {
                return activeDrone;
            }
        }
        for (var entity : mc.level.entitiesForRendering()) {
            if (entity instanceof DroneEntity drone && !drone.isRemoved() && drone.isPilotedBy(player)) {
                onPilotSynced(drone);
                return activeDrone;
            }
        }
        return null;
    }

    @Mod.EventBusSubscriber(modid = NdiDisplays.MODID, bus = Mod.EventBusSubscriber.Bus.MOD,
            value = Dist.CLIENT)
    public static final class Keys {

        public static final KeyMapping ADD_WAYPOINT = new KeyMapping(
                "key.ndidisplays.drone_waypoint",
                InputConstants.Type.KEYSYM, InputConstants.KEY_B,
                "key.categories.ndidisplays");

        /** Descend — sneak is reserved for leaving FPV. */
        public static final KeyMapping DESCEND = new KeyMapping(
                "key.ndidisplays.drone_descend",
                InputConstants.Type.KEYSYM, InputConstants.KEY_LCONTROL,
                "key.categories.ndidisplays");

        public static final KeyMapping YAW_LEFT = new KeyMapping(
                "key.ndidisplays.drone_yaw_left",
                InputConstants.Type.KEYSYM, InputConstants.KEY_LEFT,
                "key.categories.ndidisplays");

        public static final KeyMapping YAW_RIGHT = new KeyMapping(
                "key.ndidisplays.drone_yaw_right",
                InputConstants.Type.KEYSYM, InputConstants.KEY_RIGHT,
                "key.categories.ndidisplays");

        public static final KeyMapping GIMBAL_UP = new KeyMapping(
                "key.ndidisplays.drone_gimbal_up",
                InputConstants.Type.KEYSYM, InputConstants.KEY_UP,
                "key.categories.ndidisplays");

        public static final KeyMapping GIMBAL_DOWN = new KeyMapping(
                "key.ndidisplays.drone_gimbal_down",
                InputConstants.Type.KEYSYM, InputConstants.KEY_DOWN,
                "key.categories.ndidisplays");

        public static final KeyMapping GIMBAL_RESET = new KeyMapping(
                "key.ndidisplays.drone_gimbal_reset",
                InputConstants.Type.KEYSYM, InputConstants.KEY_R,
                "key.categories.ndidisplays");

        public static final KeyMapping FLIGHT_MODE = new KeyMapping(
                "key.ndidisplays.drone_flight_mode",
                InputConstants.Type.KEYSYM, InputConstants.KEY_G,
                "key.categories.ndidisplays");

        public static final KeyMapping HOVER_BRAKE = new KeyMapping(
                "key.ndidisplays.drone_brake",
                InputConstants.Type.KEYSYM, InputConstants.KEY_X,
                "key.categories.ndidisplays");

        public static final KeyMapping RTH = new KeyMapping(
                "key.ndidisplays.drone_rth",
                InputConstants.Type.KEYSYM, InputConstants.KEY_H,
                "key.categories.ndidisplays");

        private Keys() {
        }

        @SubscribeEvent
        public static void onRegisterKeys(RegisterKeyMappingsEvent event) {
            event.register(ADD_WAYPOINT);
            event.register(DESCEND);
            event.register(YAW_LEFT);
            event.register(YAW_RIGHT);
            event.register(GIMBAL_UP);
            event.register(GIMBAL_DOWN);
            event.register(GIMBAL_RESET);
            event.register(FLIGHT_MODE);
            event.register(HOVER_BRAKE);
            event.register(RTH);
            ShoulderOperatorMode.Keys.onRegisterKeys(event);
        }
    }

    @Mod.EventBusSubscriber(modid = NdiDisplays.MODID, bus = Mod.EventBusSubscriber.Bus.FORGE,
            value = Dist.CLIENT)
    public static final class Handlers {

        private static long lastLookNanos;
        private static float yawVel;
        private static float gimbalVel;
        private static float gimbalSlewTarget = Float.NaN;

        private Handlers() {
        }

        /**
         * Capture the pilot's WASD / Space / Shift inputs for the drone and zero them
         * on the player so the pilot stands stationary on the ground holding the remote.
         */
        @SubscribeEvent
        public static void onMovementInput(MovementInputUpdateEvent event) {
            Minecraft mc = Minecraft.getInstance();
            if (event.getEntity() != mc.player || ridden() == null) {
                return;
            }
            var input = event.getInput();
            capturedForward = input.forwardImpulse;
            capturedStrafe = input.leftImpulse;
            capturedJump = input.jumping;
            capturedShift = input.shiftKeyDown;

            input.forwardImpulse = 0.0F;
            input.leftImpulse = 0.0F;
            input.jumping = false;
            input.shiftKeyDown = false;
        }

        /** Apply yaw and gimbal pitch every frame with mode-appropriate inertia smoothing. */
        @SubscribeEvent
        public static void onRenderTick(TickEvent.RenderTickEvent event) {
            if (event.phase != TickEvent.Phase.START) {
                return;
            }
            Minecraft mc = Minecraft.getInstance();
            LocalPlayer player = mc.player;
            DroneEntity drone = ridden();
            if (player == null || drone == null || mc.screen != null) {
                lastLookNanos = 0L;
                yawVel = 0.0F;
                gimbalVel = 0.0F;
                gimbalSlewTarget = Float.NaN;
                return;
            }
            long now = System.nanoTime();
            float dt = lastLookNanos == 0L ? 0.016F
                    : Mth.clamp((now - lastLookNanos) / 1_000_000_000.0F, 0.001F, 0.05F);
            lastLookNanos = now;

            DroneGamepad.State pad = DroneGamepad.pollSticks(flightMode);
            float padYaw = pad != null ? pad.yawRate() : 0.0F;
            float padGimbal = pad != null ? pad.gimbalPitchRate() : 0.0F;

            float keyYaw = (Keys.YAW_RIGHT.isDown() ? 1.0F : 0.0F) - (Keys.YAW_LEFT.isDown() ? 1.0F : 0.0F);
            float keyGimbal = (Keys.GIMBAL_DOWN.isDown() ? 1.0F : 0.0F) - (Keys.GIMBAL_UP.isDown() ? 1.0F : 0.0F);

            float targetYawVel = Mth.clamp(padYaw + keyYaw, -1.0F, 1.0F) * flightMode.yawDegPerSec();
            float targetGimbalVel = Mth.clamp(padGimbal + keyGimbal, -1.0F, 1.0F) * flightMode.gimbalDegPerSec();

            // Manual gimbal input cancels automated level/nadir slew.
            if (Math.abs(targetGimbalVel) > 1.0F) {
                gimbalSlewTarget = Float.NaN;
            }

            float response = switch (flightMode) {
                case CINE -> 1.0F - (float) Math.exp(-10.0 * dt);
                case NORMAL -> 1.0F - (float) Math.exp(-16.0 * dt);
                case SPORT -> 1.0F - (float) Math.exp(-24.0 * dt);
            };
            yawVel = Mth.lerp(response, yawVel, targetYawVel);
            gimbalVel = Mth.lerp(response, gimbalVel, targetGimbalVel);
            if (Math.abs(yawVel) < 0.05F && targetYawVel == 0.0F) {
                yawVel = 0.0F;
            }
            if (Math.abs(gimbalVel) < 0.05F && targetGimbalVel == 0.0F) {
                gimbalVel = 0.0F;
            }

            // During active RTH without manual yaw input, smoothly track the RTH heading.
            if (drone.isRthActive() && targetYawVel == 0.0F) {
                float aligned = Mth.rotLerp(1.0F - (float) Math.exp(-6.0 * dt), player.getYRot(), drone.heading());
                player.setYRot(aligned);
                player.yRotO = aligned;
            } else if (yawVel != 0.0F) {
                player.setYRot(player.getYRot() + yawVel * dt);
                player.yRotO = player.getYRot();
            }

            if (Float.isFinite(gimbalSlewTarget)) {
                float nextPitch = Mth.lerp(1.0F - (float) Math.exp(-10.0 * dt), player.getXRot(), gimbalSlewTarget);
                if (Math.abs(nextPitch - gimbalSlewTarget) < 0.3F) {
                    nextPitch = gimbalSlewTarget;
                    gimbalSlewTarget = Float.NaN;
                }
                player.setXRot(Mth.clamp(nextPitch, DroneEntity.MIN_PITCH, DroneEntity.MAX_PITCH));
                player.xRotO = player.getXRot();
            } else {
                float clamped = Mth.clamp(player.getXRot() + gimbalVel * dt,
                        DroneEntity.MIN_PITCH, DroneEntity.MAX_PITCH);
                if (clamped != player.getXRot()) {
                    player.setXRot(clamped);
                    player.xRotO = clamped;
                }
            }
        }

        @SubscribeEvent
        public static void onClientTick(TickEvent.ClientTickEvent event) {
            if (event.phase != TickEvent.Phase.END) {
                return;
            }
            Minecraft mc = Minecraft.getInstance();
            LocalPlayer player = mc.player;
            DroneEntity drone = ridden();
            if (player == null || drone == null) {
                return;
            }
            if (entryGrace > 0) {
                entryGrace--;
            }
            mc.options.setCameraType(CameraType.FIRST_PERSON);

            boolean sneakHeld = capturedShift || mc.options.keyShift.isDown();
            if (mc.screen == null && sneakHeld && entryGrace <= 0) {
                NetworkHandler.CHANNEL.sendToServer(new DroneActionPacket(
                        drone.getUUID(), DroneActionPacket.Action.EXIT, 0));
                return;
            }

            float forward = mc.screen == null ? capturedForward : 0.0F;
            float strafe = mc.screen == null ? capturedStrafe : 0.0F;
            long window = mc.getWindow().getWindow();
            boolean space = GLFW.glfwGetKey(window, GLFW.GLFW_KEY_SPACE) == GLFW.GLFW_PRESS;
            float vertical = mc.screen == null && (capturedJump || mc.options.keyJump.isDown() || space)
                    ? 1.0F : 0.0F;
            if (mc.screen == null && Keys.DESCEND.isDown()) {
                vertical -= 1.0F;
            }
            boolean brake = mc.screen == null && Keys.HOVER_BRAKE.isDown();

            while (Keys.FLIGHT_MODE.consumeClick()) {
                flightMode = flightMode.next();
                player.displayClientMessage(Component.translatable(
                        "gui.ndidisplays.drone.mode_switched", flightMode.label()), true);
            }

            while (Keys.GIMBAL_RESET.consumeClick()) {
                triggerGimbalSlew(player);
            }

            while (Keys.RTH.consumeClick()) {
                NetworkHandler.CHANNEL.sendToServer(new DroneActionPacket(
                        drone.getUUID(), DroneActionPacket.Action.TOGGLE_RTH, 0));
            }

            DroneGamepad.State pad = mc.screen == null ? DroneGamepad.poll(flightMode) : null;
            if (pad != null) {
                forward = mergeAxis(forward, pad.forward());
                strafe = mergeAxis(strafe, pad.strafe());
                vertical = mergeAxis(vertical, pad.vertical());
                brake = brake || pad.brake();

                if (pad.exit()) {
                    NetworkHandler.CHANNEL.sendToServer(new DroneActionPacket(
                            drone.getUUID(), DroneActionPacket.Action.EXIT, 0));
                    return;
                }
                if (pad.menu()) {
                    ClientHooks.openDroneConfig(drone.getUUID());
                    return;
                }
                if (pad.modeNext()) {
                    flightMode = flightMode.next();
                    player.displayClientMessage(Component.translatable(
                            "gui.ndidisplays.drone.mode_switched", flightMode.label()), true);
                } else if (pad.modePrev()) {
                    flightMode = flightMode.prev();
                    player.displayClientMessage(Component.translatable(
                            "gui.ndidisplays.drone.mode_switched", flightMode.label()), true);
                }
                if (pad.gimbalReset()) {
                    triggerGimbalSlew(player);
                }
                if (pad.addWaypoint()) {
                    NetworkHandler.CHANNEL.sendToServer(new DroneActionPacket(
                            drone.getUUID(), DroneActionPacket.Action.ADD_HERE, 0));
                }
                if (pad.pathPlay()) {
                    NetworkHandler.CHANNEL.sendToServer(new DroneActionPacket(
                            drone.getUUID(), DroneActionPacket.Action.PLAY, 0));
                }
                if (pad.pathStop()) {
                    NetworkHandler.CHANNEL.sendToServer(new DroneActionPacket(
                            drone.getUUID(), DroneActionPacket.Action.STOP, 0));
                }
            }

            if (brake) {
                forward = 0.0F;
                strafe = 0.0F;
                vertical = 0.0F;
            }

            float sendForward = Mth.clamp(forward, -1.0F, 1.0F);
            float sendStrafe = Mth.clamp(strafe, -1.0F, 1.0F);
            float sendVertical = Mth.clamp(vertical, -1.0F, 1.0F);
            float sendYaw = drone.isRthActive() ? drone.heading() : player.getYRot();
            float sendPitch = Mth.clamp(player.getXRot(), DroneEntity.MIN_PITCH, DroneEntity.MAX_PITCH);
            drone.setGimbal(sendYaw, sendPitch);
            drone.applyPilotInput(sendForward, sendStrafe, sendVertical,
                    sendYaw, sendPitch, flightMode.id(), brake);
            NetworkHandler.CHANNEL.sendToServer(new DroneInputPacket(
                    drone.getUUID(), sendForward, sendStrafe, sendVertical,
                    sendYaw, sendPitch, (byte) flightMode.id(), brake));

            while (Keys.ADD_WAYPOINT.consumeClick()) {
                NetworkHandler.CHANNEL.sendToServer(new DroneActionPacket(
                        drone.getUUID(), DroneActionPacket.Action.ADD_HERE, 0));
                player.displayClientMessage(Component.translatable(
                        "gui.ndidisplays.drone.waypoint_added", drone.path().size() + 1), true);
            }
        }

        private static void triggerGimbalSlew(LocalPlayer player) {
            float ref = Float.isFinite(gimbalSlewTarget) ? gimbalSlewTarget : player.getXRot();
            gimbalSlewTarget = Math.abs(ref) < 10.0F ? DroneEntity.MAX_PITCH : 0.0F;
        }

        @SubscribeEvent(priority = EventPriority.LOWEST)
        public static void onCamera(ViewportEvent.ComputeCameraAngles event) {
            if (CameraFeedManager.isCapturing()) {
                return;
            }
            DroneEntity drone = ridden();
            if (drone == null) {
                return;
            }
            var view = drone.viewState((float) event.getPartialTick());
            moveCamera(event.getCamera(), view.pos());
            // Pilot look is the local player's rot (updated this tick by the pad/mouse).
            // The synced gimbal lags a packet behind and made the look stick feel dead.
            LocalPlayer player = Minecraft.getInstance().player;
            if (player != null && !drone.isRthActive()) {
                event.setYaw(player.getYRot());
                event.setPitch(Mth.clamp(player.getXRot(), DroneEntity.MIN_PITCH, DroneEntity.MAX_PITCH));
            } else {
                event.setYaw(view.yaw());
                event.setPitch(view.pitch());
            }
            event.setRoll(0.0F);
        }

        @SubscribeEvent
        public static void onFov(ViewportEvent.ComputeFov event) {
            if (CameraFeedManager.isCapturing()) {
                return;
            }
            DroneEntity drone = ridden();
            if (drone != null) {
                event.setFOV(drone.getFov());
            }
        }

        @SubscribeEvent
        public static void onHand(RenderHandEvent event) {
            if (active()) {
                event.setCanceled(true);
            }
        }

        @SubscribeEvent
        public static void onOverlay(RenderGuiOverlayEvent.Post event) {
            if (event.getOverlay() != VanillaGuiOverlay.CROSSHAIR.type() || !active()) {
                return;
            }
            Minecraft mc = Minecraft.getInstance();
            DroneEntity drone = ridden();
            if (drone == null) {
                return;
            }
            var g = event.getGuiGraphics();
            int w = mc.getWindow().getGuiScaledWidth();
            int h = mc.getWindow().getGuiScaledHeight();
            int mx = Math.round(w * 0.07F);
            int my = Math.round(h * 0.07F);
            int arm = Math.max(8, Math.min(w, h) / 14);
            int c = 0xA0FFFFFF;

            // Cinema frame corner brackets
            g.fill(mx, my, mx + arm, my + 1, c);
            g.fill(mx, my, mx + 1, my + arm, c);
            g.fill(w - mx - arm, my, w - mx, my + 1, c);
            g.fill(w - mx - 1, my, w - mx, my + arm, c);
            g.fill(mx, h - my - 1, mx + arm, h - my, c);
            g.fill(mx, h - my - arm, mx + 1, h - my, c);
            g.fill(w - mx - arm, h - my - 1, w - mx, h - my, c);
            g.fill(w - mx - 1, h - my - arm, w - mx, h - my, c);

            // Center crosshair + subtle artificial horizon bank indicator
            int cx = w / 2;
            int cy = h / 2;
            g.fill(cx - 5, cy, cx + 6, cy + 1, c);
            g.fill(cx, cy - 5, cx + 1, cy + 6, c);
            int bankOffset = Math.round(Mth.clamp(drone.bodyRoll() * 0.6F, -12.0F, 12.0F));
            int pitchOffset = Math.round(Mth.clamp(drone.bodyPitch() * 0.6F, -12.0F, 12.0F));
            g.fill(cx - 24, cy + pitchOffset - bankOffset / 2, cx - 12, cy + pitchOffset - bankOffset / 2 + 1, 0x70FFFFFF);
            g.fill(cx + 13, cy + pitchOffset + bankOffset / 2, cx + 25, cy + pitchOffset + bankOffset / 2 + 1, 0x70FFFFFF);

            // Top-center compass heading tape
            float hdg = Mth.wrapDegrees(drone.heading());
            float compassDeg = (hdg + 360.0F) % 360.0F;
            String cardinal = cardinalLabel(compassDeg);
            String hdgText = String.format("%s  %03d°", cardinal, Math.round(compassDeg));
            int hdgW = mc.font.width(hdgText);
            g.fill(cx - hdgW / 2 - 6, my + 1, cx + hdgW / 2 + 6, my + 13, 0x60000000);
            g.drawString(mc.font, hdgText, cx - hdgW / 2, my + 3, 0xFFFFFFFF, true);

            // Top-left REC + mode + flight state pills
            int leftY = my + 3;
            if (drone.isLive()) {
                g.drawString(mc.font, "● REC  " + drone.getEffectiveSourceName(),
                        mx + 3, leftY, 0xFFE04A3A, true);
                leftY += 11;
            }
            DroneFlightControl.StickMode stickMode = ClientConfig.DRONE_STICK_MODE.get();
            String modeTag = "[" + flightMode.shortLabel() + " · " + stickMode.badge() + "]";
            int modeColor = switch (flightMode) {
                case CINE -> 0xFF66D9EF;
                case NORMAL -> 0xFF8BE9FD;
                case SPORT -> 0xFFFFB86C;
            };
            g.drawString(mc.font, modeTag, mx + 3, leftY, modeColor, true);

            DronePhysics.FlightState fState = drone.flightState();
            boolean brakeHeld = Keys.HOVER_BRAKE.isDown()
                    || (DroneGamepad.lastState() != null && DroneGamepad.lastState().brake());
            if (drone.isRthActive() || fState == DronePhysics.FlightState.RTH) {
                g.drawString(mc.font, "  [RTH]", mx + 3 + mc.font.width(modeTag), leftY, 0xFFFF5555, true);
            } else if (brakeHeld || fState == DronePhysics.FlightState.BRAKE) {
                g.drawString(mc.font, "  [BRAKE]", mx + 3 + mc.font.width(modeTag), leftY, 0xFFFFD866, true);
            } else if (drone.path().isPlaying()) {
                g.drawString(mc.font, "  [AUTO]", mx + 3 + mc.font.width(modeTag), leftY, 0xFF50FA7B, true);
            }

            // Top-right FOV + vertical gimbal pitch scale (top = +45° up, bottom = -85° down)
            String fovText = String.format("%.0f°  G:%+.0f°", drone.getFov(), -drone.gimbalPitch());
            g.drawString(mc.font, fovText, w - mx - mc.font.width(fovText) - 3, my + 3, 0xFFFFFFFF, true);

            int barX = w - mx - 8;
            int barTop = cy - 42;
            int barBot = cy + 42;
            g.fill(barX, barTop, barX + 2, barBot, 0x55FFFFFF);
            float zeroFrac = (0.0F - DroneEntity.MIN_PITCH) / (DroneEntity.MAX_PITCH - DroneEntity.MIN_PITCH);
            int zeroY = Math.round(Mth.lerp(zeroFrac, barTop, barBot));
            g.fill(barX - 3, zeroY, barX + 5, zeroY + 1, 0x90FFFFFF);
            float gimbalFrac = Mth.clamp(
                    (drone.gimbalPitch() - DroneEntity.MIN_PITCH) / (DroneEntity.MAX_PITCH - DroneEntity.MIN_PITCH),
                    0.0F, 1.0F);
            int markerY = Math.round(Mth.lerp(gimbalFrac, barTop, barBot));
            g.fill(barX - 4, markerY - 1, barX + 6, markerY + 2, 0xFF66D9EF);

            // Bottom telemetry bar
            String telem = String.format("ALT %.1fm   H.SPD %.1f m/s   V.SPD %+.1f m/s   DIST %.0fm   RPM %.0f%%",
                    drone.altitudeAgl(), drone.horizontalSpeed(), drone.verticalSpeed(),
                    drone.homeDistance(), drone.rotorRpm() * 100.0F);
            g.fill(mx + 2, h - my - 24, mx + 8 + mc.font.width(telem), h - my - 13, 0x50000000);
            g.drawString(mc.font, telem, mx + 4, h - my - 22, 0xFFEAEAEA, true);

            // Compact dual-stick visualizer when controller is connected
            DroneGamepad.State pad = DroneGamepad.lastState();
            if (pad != null) {
                int boxSize = 24;
                int boxY = h - my - 52;
                drawStickBox(g, mx + 4, boxY, boxSize, pad.lx(), pad.ly());
                drawStickBox(g, mx + 34, boxY, boxSize, pad.rx(), pad.ry());
                g.drawString(mc.font, pad.family().label(), mx + 64, boxY + 8, 0xA0FFFFFF, true);
            }

            String hint = drone.path().isPlaying()
                    ? Component.translatable("gui.ndidisplays.drone.path_playing").getString()
                    : Component.translatable("gui.ndidisplays.drone.controls").getString();
            g.drawString(mc.font, hint, mx + 4, h - my - 11, 0xC0C0C0C0, true);
        }

        private static void drawStickBox(GuiGraphics g, int x, int y, int size, float sx, float sy) {
            g.fill(x, y, x + size, y + size, 0x55000000);
            g.fill(x, y, x + size, y + 1, 0x70FFFFFF);
            g.fill(x, y + size - 1, x + size, y + size, 0x70FFFFFF);
            g.fill(x, y, x + 1, y + size, 0x70FFFFFF);
            g.fill(x + size - 1, y, x + size, y + size, 0x70FFFFFF);
            int half = size / 2;
            int dotX = x + half + Math.round(Mth.clamp(sx, -1.0F, 1.0F) * (half - 3));
            int dotY = y + half + Math.round(Mth.clamp(sy, -1.0F, 1.0F) * (half - 3));
            g.fill(dotX - 1, dotY - 1, dotX + 2, dotY + 2, 0xFF66D9EF);
        }

        private static String cardinalLabel(float deg) {
            final String[] dirs = {"S", "SW", "W", "NW", "N", "NE", "E", "SE"};
            int idx = Math.round(deg / 45.0F) & 7;
            return dirs[idx];
        }
    }

    private static float mergeAxis(float keyboard, float pad) {
        return Math.abs(pad) > Math.abs(keyboard) ? pad : keyboard;
    }

    /**
     * {@link Camera#setPosition} is protected. Official mappings in dev, intermediary
     * at runtime — try both so FPV sits on the lens.
     */
    private static void moveCamera(Camera camera, Vec3 pos) {
        for (String name : new String[]{"setPosition", "m_90584_"}) {
            try {
                var method = Camera.class.getDeclaredMethod(name, double.class, double.class, double.class);
                method.setAccessible(true);
                method.invoke(camera, pos.x, pos.y, pos.z);
                return;
            } catch (ReflectiveOperationException ignored) {
            }
        }
    }
}
