package dev.nano.ndidisplays.client.gui;

import dev.nano.ndidisplays.ClientConfig;
import dev.nano.ndidisplays.block.NdiCameraBlockEntity;
import dev.nano.ndidisplays.client.ShoulderOperatorMode;
import dev.nano.ndidisplays.client.ndi.NdiHost;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractSliderButton;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.CycleButton;
import net.minecraft.network.chat.Component;

/** The handheld camera's settings. They belong to the player carrying it, so they live in the client config. */
public class HandheldCameraScreen extends NdiScreen {

    public HandheldCameraScreen() {
        super(Component.translatable("item.ndidisplays.handheld_camera"));
    }

    @Override
    protected void init() {
        int left = width / 2 - 130;
        int y = 44;
        addRenderableWidget(CycleButton.onOffBuilder(ClientConfig.HANDHELD_BROADCAST.get())
                .create(left, y, 260, 20, Component.translatable("gui.ndidisplays.camera.live"),
                        (b, on) -> ClientConfig.HANDHELD_BROADCAST.set(on)));
        y += 24;
        addRenderableWidget(CycleButton.<Integer>builder(r -> Component.literal(NdiCameraBlockEntity.resolutionName(r)))
                .withValues(0, 1, 2, 3, 4)
                .withInitialValue(ClientConfig.HANDHELD_RESOLUTION.get())
                .create(left, y, 128, 20, Component.translatable("gui.ndidisplays.camera.resolution"),
                        (b, r) -> ClientConfig.HANDHELD_RESOLUTION.set(r)));
        int fps = ClientConfig.HANDHELD_FPS.get();
        addRenderableWidget(CycleButton.<Integer>builder(f -> Component.literal(f + " fps"))
                .withValues(24, 30, 60)
                .withInitialValue(fps >= 45 ? 60 : fps >= 27 ? 30 : 24)
                .displayOnlyValue()
                .create(left + 132, y, 128, 20, Component.translatable("gui.ndidisplays.camera.fps"),
                        (b, f) -> ClientConfig.HANDHELD_FPS.set(f)));
        y += 24;
        addRenderableWidget(new AbstractSliderButton(left, y, 260, 20, Component.empty(),
                (ClientConfig.HANDHELD_LENS.get() - 5.0) / 95.0) {
            {
                updateMessage();
            }

            @Override
            protected void updateMessage() {
                setMessage(Component.translatable("gui.ndidisplays.handheld.lens", Math.round(5.0 + value * 95.0)));
            }

            @Override
            protected void applyValue() {
                ClientConfig.HANDHELD_LENS.set(5.0 + value * 95.0);
            }
        });
        y += 32;
        addRenderableWidget(Button.builder(Component.translatable("gui.ndidisplays.handheld.look"), b -> {
            onClose();
            ShoulderOperatorMode.setActive(true);
        }).bounds(left, y, 128, 20).build());
        addRenderableWidget(Button.builder(Component.translatable("gui.done"), b -> onClose())
                .bounds(left + 132, y, 128, 20).build());
    }

    @Override
    public void onClose() {
        ClientConfig.SPEC.save();
        super.onClose();
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        renderBackground(g);
        super.render(g, mouseX, mouseY, partialTick);
        g.drawCenteredString(font, title, width / 2, 8, 0xFFFFFF);
        boolean sending = NdiHost.shouldBroadcastHandheld();
        g.drawCenteredString(font, Component.literal(sending && minecraft != null && minecraft.player != null
                        ? "MC Handheld " + minecraft.player.getGameProfile().getName() : "Off air"),
                width / 2, 30, sending ? 0x55FF55 : 0xA0A8B0);
        g.drawCenteredString(font, Component.translatable("gui.ndidisplays.handheld.hint"), width / 2, 152, 0xA0A8B0);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
