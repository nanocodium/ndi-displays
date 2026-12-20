package dev.nano.ndidisplays.client.gui;

import dev.nano.ndidisplays.NdiDisplays;
import dev.nano.ndidisplays.block.NdiCameraBlockEntity;
import dev.nano.ndidisplays.client.CameraFeedManager;
import dev.nano.ndidisplays.net.CameraAimPacket;
import dev.nano.ndidisplays.net.NetworkHandler;
import net.minecraft.client.CameraType;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Marker;
import net.minecraft.world.entity.EntityType;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ViewportEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.lwjgl.glfw.GLFW;

/** A stationary operator looking through the mounted lens. No player teleport is needed. */
@Mod.EventBusSubscriber(modid = NdiDisplays.MODID, value = Dist.CLIENT)
public final class MountedCameraScreen extends Screen {
    private final NdiCameraBlockEntity camera;
    private Entity previousCamera;
    private CameraType previousType;
    private Marker eye;
    private float pan, tilt, fov;
    private float savedEyeHeight, savedEyeHeightOld;
    private double lastX, lastY;
    private boolean haveMouse, dirty;

    /** Degrees a second, for a crane that is on air. */
    private static final float SWING = 30.0F, LIFT = 18.0F;
    /** While a key is held the server is told again this often; it stops a rig it hears nothing of. */
    private static final int REPEAT_TICKS = 10;
    private final boolean remote;
    /** Seen through the lens, or from where the operator stands. */
    private boolean through;
    private boolean forward, back, left, right;
    private float speedA, speedB;
    private double rigA, rigB;
    private int repeat;
    private int lastKey = -1;

    public MountedCameraScreen(NdiCameraBlockEntity camera) {
        this(camera, false);
    }

    /** @param remote held in the hand: reaches further, and starts from the operator's own eyes */
    public MountedCameraScreen(NdiCameraBlockEntity camera, boolean remote) {
        super(Component.literal("Camera operator"));
        this.camera = camera;
        this.remote = remote;
        through = !remote;
        pan = camera.getPan(); tilt = camera.getTilt(); fov = camera.getFov();
    }

    @Override
    protected void init() {
        font = SmoothFont.menus();
        if (through) {
            lookThrough();
        }
        haveMouse = false;
        GLFW.glfwSetInputMode(minecraft.getWindow().getWindow(), GLFW.GLFW_CURSOR, GLFW.GLFW_CURSOR_DISABLED);
    }

    public static boolean inReach(NdiCameraBlockEntity camera, boolean remote) {
        var player = Minecraft.getInstance().player;
        double reach = remote ? 128 : 64;
        return player != null && player.distanceToSqr(camera.getBlockPos().getCenter()) <= reach * reach;
    }

    private void lookThrough() {
        if (eye == null && minecraft.level != null) {
            previousCamera = minecraft.getCameraEntity();
            savedEyeHeight = minecraft.gameRenderer.getMainCamera().eyeHeight;
            savedEyeHeightOld = minecraft.gameRenderer.getMainCamera().eyeHeightOld;
            previousType = minecraft.options.getCameraType();
            eye = new Marker(EntityType.MARKER, minecraft.level);
            eye.setInvisible(true);
            updateView(0);
            minecraft.setCameraEntity(eye);
            minecraft.options.setCameraType(CameraType.FIRST_PERSON);
        }
    }

    private void lookAway() {
        if (eye != null) {
            minecraft.setCameraEntity(previousCamera != null ? previousCamera : minecraft.player);
            minecraft.options.setCameraType(previousType);
            minecraft.gameRenderer.getMainCamera().eyeHeight = savedEyeHeight;
            minecraft.gameRenderer.getMainCamera().eyeHeightOld = savedEyeHeightOld;
            eye.discard();
            eye = null;
        }
    }

    // ------------------------------------------------------------------ driving the rig

    @Override
    public boolean keyPressed(int key, int scan, int modifiers) {
        if (hold(key, scan, true)) {
            return true;
        }
        if (key == lastKey) {
            return true; // held down: the keys below are switches
        }
        lastKey = key;
        if (camera.canDrive() && minecraft.options.keyJump.matches(key, scan)) {
            if (camera.isManual()) {
                forward = back = left = right = false;
                speedA = speedB = 0;
                takeOver();
                send(false);
            } else {
                takeOver();
                send(true);
            }
            return true;
        }
        if (key == GLFW.GLFW_KEY_V) {
            through = !through;
            if (through) {
                lookThrough();
            } else {
                lookAway();
            }
            return true;
        }
        return super.keyPressed(key, scan, modifiers);
    }

    @Override
    public boolean keyReleased(int key, int scan, int modifiers) {
        if (key == lastKey) {
            lastKey = -1;
        }
        return hold(key, scan, false) || super.keyReleased(key, scan, modifiers);
    }

    private boolean hold(int key, int scan, boolean down) {
        if (!camera.canDrive()) {
            return false;
        }
        var options = minecraft.options;
        if (key == GLFW.GLFW_KEY_UP || options.keyUp.matches(key, scan)) {
            forward = down;
        } else if (key == GLFW.GLFW_KEY_DOWN || options.keyDown.matches(key, scan)) {
            back = down;
        } else if (key == GLFW.GLFW_KEY_LEFT || options.keyLeft.matches(key, scan)) {
            left = down;
        } else if (key == GLFW.GLFW_KEY_RIGHT || options.keyRight.matches(key, scan)) {
            right = down;
        } else {
            return false;
        }
        return true;
    }

    private static int way(boolean plus, boolean minus) {
        return plus == minus ? 0 : plus ? 1 : -1;
    }

    /** From where the rig is seen to be, and as far on as it still rolls. */
    private void takeOver() {
        double[] at = camera.rigPosition();
        rigA = at[0] + speedA * NdiCameraBlockEntity.RIG_WEIGHT;
        rigB = at[1] + speedB * NdiCameraBlockEntity.RIG_WEIGHT;
    }

    private void send(boolean manual) {
        repeat = 0;
        camera.drive(manual, rigA, rigB, speedA, speedB);
        if (minecraft.getConnection() != null) {
            NetworkHandler.CHANNEL.sendToServer(new dev.nano.ndidisplays.net.CameraDrivePacket(
                    camera.getBlockPos(), manual, rigA, rigB, speedA, speedB));
        }
    }

    private void driveRig() {
        if (!camera.canDrive()) {
            return;
        }
        boolean jib = camera.getKind() == dev.nano.ndidisplays.block.CameraKind.JIB;
        boolean here = minecraft.isWindowActive(); // a key let go of elsewhere is never heard of
        float a = !here ? 0 : jib ? way(right, left) * SWING : way(forward, back) * camera.getTrackSpeed();
        float b = here && jib ? way(forward, back) * LIFT : 0;
        boolean moving = speedA != 0 || speedB != 0;
        if (a != speedA || b != speedB) {
            takeOver();
            speedA = a;
            speedB = b;
            send(true);
        } else if (moving && ++repeat >= REPEAT_TICKS) {
            rigA += speedA * REPEAT_TICKS / 20.0;
            rigB += speedB * REPEAT_TICKS / 20.0;
            send(true);
        }
    }

    // Read raw cursor coordinates once per frame. GUI mouseMoved callbacks also receive
    // scaled/repositioned coordinates; mixing those with a disabled cursor causes jumps.
    private void pollMouse() {
        if (!minecraft.isWindowActive()) { haveMouse = false; return; }
        try (var stack = org.lwjgl.system.MemoryStack.stackPush()) {
            var x = stack.mallocDouble(1);
            var y = stack.mallocDouble(1);
            GLFW.glfwGetCursorPos(minecraft.getWindow().getWindow(), x, y);
            double px = x.get(0), py = y.get(0);
            if (haveMouse) {
                float sensitivity = 0.12F * fov / 70F;
                pan = Mth.wrapDegrees(pan + (float)(px - lastX) * sensitivity);
                tilt = Mth.clamp(tilt - (float)(py - lastY) * sensitivity, -85, 85);
                if (px != lastX || py != lastY) dirty = true;
            }
            lastX = px; lastY = py; haveMouse = true;
        }
    }

    @Override
    public boolean mouseScrolled(double x, double y, double amount) {
        fov = Mth.clamp(fov - (float)amount * 2, 10, 110);
        camera.aim(pan, tilt, fov);
        dirty = true;
        return true;
    }

    private void flush() {
        if (dirty && minecraft.getConnection() != null) {
            NetworkHandler.CHANNEL.sendToServer(new CameraAimPacket(camera.getBlockPos(), pan, tilt, fov));
            dirty = false;
        }
    }

    @Override
    public void tick() {
        if (minecraft.player == null || minecraft.level != camera.getLevel() || camera.isRemoved()
                || minecraft.player.isDeadOrDying()
                || !inReach(camera, remote)) {
            onClose();
            return;
        }
        flush();
        driveRig();
    }

    private void updateView(float partialTick) {
        // Keep local aiming authoritative between echoed server updates.
        camera.aim(pan, tilt, fov);
        if (eye == null) return;
        var view = camera.getViewState(partialTick);
        var pos = view.pos();
        eye.setPos(pos.x, pos.y, pos.z);
        // Camera caches eye height between setups; a marker has no eye-height offset.
        var mainCamera = minecraft.gameRenderer.getMainCamera();
        mainCamera.eyeHeight = mainCamera.eyeHeightOld = 0;
        eye.xOld = eye.xo = eye.getX();
        eye.yOld = eye.yo = eye.getY();
        eye.zOld = eye.zo = eye.getZ();
        eye.setYRot(view.yaw()); eye.yRotO = view.yaw();
        eye.setXRot(view.pitch()); eye.xRotO = view.pitch();
    }

    @SubscribeEvent
    public static void frame(TickEvent.RenderTickEvent event) {
        if (event.phase == TickEvent.Phase.START
                && Minecraft.getInstance().screen instanceof MountedCameraScreen screen) {
            screen.pollMouse();
            screen.updateView(event.renderTickTime);
        }
    }

    @SubscribeEvent
    public static void hideHand(net.minecraftforge.client.event.RenderHandEvent event) {
        if (Minecraft.getInstance().screen instanceof MountedCameraScreen screen && screen.through) event.setCanceled(true);
    }

    @SubscribeEvent
    public static void lens(ViewportEvent.ComputeFov event) {
        if (!CameraFeedManager.isCapturing()
                && Minecraft.getInstance().screen instanceof MountedCameraScreen screen && screen.through) {
            event.setFOV(screen.fov);
        }
    }

    @Override
    public void render(GuiGraphics g, int x, int y, float partialTick) {
        // The hotbar and the bars over it are only there in the operator's own view.
        int bottom = height - (through ? 25 : 66);
        g.fill(width / 2 - 170, bottom - (camera.canDrive() ? 17 : 4), width / 2 + 170, bottom + 12, 0x90000000);
        g.drawCenteredString(font, Component.translatable("gui.ndidisplays.operator.aim",
                Component.translatable(through ? "gui.ndidisplays.operator.own_eyes"
                        : "gui.ndidisplays.operator.lens")), width / 2, bottom, 0xFFFFFF);
        if (camera.canDrive()) {
            boolean jib = camera.getKind() == dev.nano.ndidisplays.block.CameraKind.JIB;
            var o = minecraft.options;
            Component drive = jib
                    ? Component.translatable("gui.ndidisplays.operator.jib", o.keyLeft.getTranslatedKeyMessage(),
                            o.keyRight.getTranslatedKeyMessage(), o.keyUp.getTranslatedKeyMessage(),
                            o.keyDown.getTranslatedKeyMessage())
                    : Component.translatable("gui.ndidisplays.operator.dolly", o.keyUp.getTranslatedKeyMessage(),
                            o.keyDown.getTranslatedKeyMessage());
            Component toggle = Component.translatable(camera.isManual() ? "gui.ndidisplays.operator.let_go"
                    : "gui.ndidisplays.operator.stop", o.keyJump.getTranslatedKeyMessage());
            g.drawCenteredString(font, drive.copy().append("   ").append(toggle), width / 2, bottom - 13, 0xFFFFFF);
            Component state = jib && camera.jibSeat() != null
                    ? Component.translatable("gui.ndidisplays.operator.seat_taken")
                    : Component.translatable("gui.ndidisplays.camera.moves").append(": ").append(Component.translatable(
                            camera.isManual() ? "gui.ndidisplays.camera.by_hand" : "gui.ndidisplays.camera.by_itself"));
            g.drawCenteredString(font, state, width / 2, 25, camera.isManual() ? 0x55FFFF : 0xAAAAAA);
        }
        g.drawCenteredString(font, camera.getEffectiveSourceName(), width / 2, 12, 0xFFFFFF);
    }

    @Override
    public void removed() {
        flush();
        if (speedA != 0 || speedB != 0) {
            takeOver();
            speedA = speedB = 0;
            send(true);
        }
        lookAway();
        GLFW.glfwSetInputMode(minecraft.getWindow().getWindow(), GLFW.GLFW_CURSOR, GLFW.GLFW_CURSOR_NORMAL);
        super.removed();
    }

    @Override
    public boolean isPauseScreen() { return false; }
}

