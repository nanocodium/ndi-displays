package dev.nano.ndidisplays.client.gui;

import dev.nano.ndidisplays.block.CameraMenu;
import dev.nano.ndidisplays.block.NdiCameraBlockEntity;
import dev.nano.ndidisplays.client.ndi.NdiManager;
import dev.nano.ndidisplays.net.CameraAimPacket;
import dev.nano.ndidisplays.net.NetworkHandler;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractSliderButton;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.CycleButton;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.network.chat.Component;

import java.util.function.DoubleConsumer;

/** Configuration screen for all camera rigs (broadcast / PTZ / jib / track dolly). */
public class CameraConfigScreen extends NdiScreen {

    private final NdiCameraBlockEntity camera;

    private EditBox sourceBox;
    private final CameraMenu menu;

    public CameraConfigScreen(NdiCameraBlockEntity camera) {
        // Locale.ROOT: a Turkish locale lowercases "JIB" to "jıb" (dotless i), which would
        // miss the translation key and show the raw key as the window title.
        super(Component.translatable("gui.ndidisplays.camera.title."
                + camera.getKind().name().toLowerCase(java.util.Locale.ROOT)));
        this.camera = camera;
        watchBlock(this.camera);
        this.menu = new CameraMenu(camera);
    }

    @Override
    protected void init() {
        int cx = width / 2;
        int left = cx - 130;
        int y = 36;

        sourceBox = new EditBox(font, left, y, 260, 20, Component.translatable("gui.ndidisplays.camera.source"));
        sourceBox.setMaxLength(128);
        sourceBox.setValue(camera.getSourceName());
        sourceBox.setHint(Component.literal(camera.getEffectiveSourceName()));
        addRenderableWidget(sourceBox);
        y += 26;

        addRenderableWidget(CycleButton.onOffBuilder(menu.active)
                .create(left, y, 128, 20, Component.translatable("gui.ndidisplays.camera.live"),
                        (btn, val) -> menu.active = val));
        addRenderableWidget(CycleButton.<Integer>builder(idx -> Component.literal(
                        dev.nano.ndidisplays.block.NdiCameraBlockEntity.resolutionName(idx)))
                .withValues(0, 1, 2, 3, 4)
                .withInitialValue(menu.resolution)
                .create(left + 132, y, 128, 20, Component.translatable("gui.ndidisplays.camera.resolution"),
                        (btn, val) -> menu.resolution = val));
        y += 24;

        addRenderableWidget(CycleButton.<Integer>builder(f -> Component.literal(f + " fps"))
                .withValues(24, 30, 60)
                .withInitialValue(menu.fps)
                .displayOnlyValue()
                .create(left, y, 128, 20, Component.translatable("gui.ndidisplays.camera.fps"),
                        (btn, val) -> menu.fps = val));
        addRenderableWidget(slider(left + 132, y, 128, menu.fov, 15, 100,
                v -> menu.fov = (float) v, v -> String.format("Zoom (FOV): %.0f°", v)));
        y += 24;

        addRenderableWidget(slider(left, y, 128, menu.pan, -180, 180,
                v -> menu.pan = (float) v, v -> String.format("Pan: %+.0f°", v)));
        addRenderableWidget(slider(left + 132, y, 128, menu.tilt, -85, 85,
                v -> menu.tilt = (float) v, v -> String.format("Tilt: %+.0f°", v)));
        y += 24;

        switch (camera.getKind()) {
            case PTZ -> {
                addRenderableWidget(slider(left, y, 260, menu.aux1, 5, 180,
                        v -> menu.aux1 = (float) v, v -> String.format("Slew speed: %.0f°/s", v)));
                y += 24;
            }
            case JIB -> {
                // Upper bound comes from the block entity rather than a literal, so the slider
                // can never again disagree with what applyConfig will accept — that mismatch is
                // what kept the arm pinned at 8m after the limit was raised.
                addRenderableWidget(slider(left, y, 128, menu.aux1, 2,
                        dev.nano.ndidisplays.block.NdiCameraBlockEntity.MAX_JIB_ARM,
                        v -> menu.aux1 = (float) v, v -> String.format("Arm length: %.1f m", v)));
                addRenderableWidget(slider(left + 132, y, 128, menu.aux2, 10, 170,
                        v -> menu.aux2 = (float) v, v -> String.format("Sweep: %.0f°", v)));
                y += 24;
                addRenderableWidget(slider(left, y, 260, menu.aux3, 4, 40,
                        v -> menu.aux3 = (float) v, v -> String.format("Sweep period: %.0f s", v)));
                y += 24;
            }
            case TRACK -> {
                addRenderableWidget(slider(left, y, 128, menu.aux1, 0.1, 4,
                        v -> menu.aux1 = (float) v, v -> String.format("Dolly speed: %.2f m/s", v)));
                addRenderableWidget(slider(left + 132, y, 128, menu.aux2, 0,
                        dev.nano.ndidisplays.block.NdiCameraBlockEntity.MAX_TRACK_COLUMN,
                        v -> menu.aux2 = (float) v, v -> String.format("Column: %.1f m", v)));
                y += 24;
            }
            default -> {
            }
        }
        addRenderableWidget(Button.builder(Component.literal("Take control"), b -> {
            flushAim();
            minecraft.setScreen(new MountedCameraScreen(camera));
        }).bounds(left, y, camera.canDrive() ? 128 : 260, 20).build());
        if (camera.canDrive()) {
            addRenderableWidget(CycleButton.booleanBuilder(
                            Component.translatable("gui.ndidisplays.camera.by_hand"),
                            Component.translatable("gui.ndidisplays.camera.by_itself"))
                    .withInitialValue(camera.isManual())
                    .create(left + 132, y, 128, 20, Component.translatable("gui.ndidisplays.camera.moves"),
                            (btn, val) -> {
                                double[] at = camera.rigPosition();
                                camera.drive(val, at[0], at[1], 0, 0);
                                NetworkHandler.CHANNEL.sendToServer(new dev.nano.ndidisplays.net.CameraDrivePacket(
                                        camera.getBlockPos(), val, at[0], at[1], 0, 0));
                            }));
        }
        y += 26;

        addRenderableWidget(Button.builder(Component.translatable("gui.ndidisplays.winch.apply"), b -> apply())
                .bounds(cx - 130, y, 128, 20).build());
        addRenderableWidget(Button.builder(Component.translatable("gui.cancel"), b -> onClose())
                .bounds(cx + 2, y, 128, 20).build());
    }

    private void flushAim() {
        CameraAimPacket moved = menu.aim();
        if (moved != null) {
            NetworkHandler.CHANNEL.sendToServer(moved);
        }
    }

    @Override
    public void tick() { super.tick(); flushAim(); }

    @Override
    public void removed() { flushAim(); super.removed(); }

    private void apply() {
        flushAim();
        menu.source = sourceBox.getValue();
        NetworkHandler.CHANNEL.sendToServer(menu.packet());
        onClose();
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        renderBackground(graphics);
        super.render(graphics, mouseX, mouseY, partialTick);
        graphics.drawCenteredString(font, title, width / 2, 8, 0xFFFFFF);
        String status = NdiManager.isAvailable()
                ? "NDI output: " + camera.getEffectiveSourceName()
                : NdiManager.getStatus();
        graphics.drawCenteredString(font, Component.literal(status), width / 2, height - 28,
                NdiManager.isAvailable() ? 0x55FF55 : 0xFF5555);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    private interface LabelFormatter {
        String label(double value);
    }

    private static AbstractSliderButton slider(int x, int y, int w, double initial, double min, double max,
                                               DoubleConsumer out, LabelFormatter fmt) {
        return new AbstractSliderButton(x, y, w, 20, Component.empty(),
                (Math.max(min, Math.min(max, initial)) - min) / (max - min)) {
            {
                updateMessage();
            }

            private double actual() {
                return min + value * (max - min);
            }

            @Override
            protected void updateMessage() {
                setMessage(Component.literal(fmt.label(actual())));
            }

            @Override
            protected void applyValue() {
                out.accept(actual());
            }
        };
    }
}
