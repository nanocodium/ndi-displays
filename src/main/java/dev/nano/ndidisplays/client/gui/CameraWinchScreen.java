package dev.nano.ndidisplays.client.gui;

import dev.nano.ndidisplays.activecam.ActiveCamBounds;
import dev.nano.ndidisplays.activecam.ActiveCamPose;
import dev.nano.ndidisplays.block.ActiveCamControllerBlockEntity;
import dev.nano.ndidisplays.block.CameraWinchBlockEntity;
import dev.nano.ndidisplays.client.ActiveCamClientState;
import dev.nano.ndidisplays.net.ActiveCamActionPacket;
import dev.nano.ndidisplays.net.NetworkHandler;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;

/** One of the cable cam's four winches: which desk runs it, how much cable is out, and letting go of the rig. */
public class CameraWinchScreen extends NdiScreen {

    private final CameraWinchBlockEntity winch;
    private Button open;
    private Button unlink;

    public CameraWinchScreen(CameraWinchBlockEntity winch) {
        super(Component.translatable("block.ndidisplays.camera_winch"));
        this.winch = winch;
    }

    private ActiveCamControllerBlockEntity desk() {
        BlockPos at = winch.getControllerPos();
        return at != null && winch.getLevel() != null
                && winch.getLevel().getBlockEntity(at) instanceof ActiveCamControllerBlockEntity desk ? desk : null;
    }

    @Override
    protected void init() {
        int left = width / 2 - 130;
        open = addRenderableWidget(Button.builder(Component.translatable("gui.ndidisplays.camera_winch.open"), b -> {
            if (desk() != null && minecraft != null) {
                minecraft.setScreen(new ActiveCamControllerScreen(desk()));
            }
        }).bounds(left, 100, 260, 20).build());
        unlink = addRenderableWidget(Button.builder(Component.translatable("gui.ndidisplays.camera_winch.unlink"), b -> {
            if (winch.getControllerPos() != null) {
                NetworkHandler.CHANNEL.sendToServer(new ActiveCamActionPacket(
                        winch.getControllerPos(), ActiveCamActionPacket.Action.UNLINK));
            }
        }).bounds(left, 124, 128, 20).build());
        addRenderableWidget(Button.builder(Component.translatable("gui.done"), b -> onClose())
                .bounds(left + 132, 124, 128, 20).build());
        tick();
    }

    @Override
    public void tick() {
        open.active = desk() != null;
        unlink.active = winch.getControllerPos() != null;
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        renderBackground(g);
        super.render(g, mouseX, mouseY, partialTick);
        g.drawCenteredString(font, title, width / 2, 8, 0xFFFFFF);
        BlockPos at = winch.getControllerPos();
        int left = width / 2 - 130;
        if (at == null) {
            g.drawWordWrap(font, Component.translatable("gui.ndidisplays.camera_winch.how"), left, 36, 260, 0xC0C8D0);
            return;
        }
        g.drawString(font, Component.translatable("gui.ndidisplays.activecam.winch_bound", at.getX(), at.getY(), at.getZ()),
                left, 36, 0x55FF55);
        ActiveCamPose cam = ActiveCamClientState.interpolated(at, partialTick);
        g.drawString(font, Component.translatable("gui.ndidisplays.camera_winch.cable", cam == null ? "--"
                        : String.format(java.util.Locale.ROOT, "%.1f", ActiveCamBounds.drumOf(winch.getBlockPos()).distanceTo(cam.position()))),
                left, 52, 0xC0C8D0);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
