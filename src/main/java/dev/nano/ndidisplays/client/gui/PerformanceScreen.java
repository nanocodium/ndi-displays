package dev.nano.ndidisplays.client.gui;

import dev.nano.ndidisplays.ClientConfig;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.CycleButton;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

import java.util.Locale;
import java.util.function.Consumer;

/** One button for how hard the mod works this machine, and the single settings it stands for. */
public class PerformanceScreen extends NdiScreen {

    private static final String KEY = "gui.ndidisplays.options.";

    /** The options page. It loads the textures again when it is left, if they have to be. */
    private final Screen parent;

    public PerformanceScreen(Screen parent) {
        super(Component.translatable(KEY + "performance"));
        this.parent = parent;
    }

    /** Low, medium, high, ultra and round again. */
    static Button modeButton(int x, int y, int width, Runnable changed) {
        return Button.builder(modeName(), b -> {
            ClientConfig.usePerformance(switch (ClientConfig.performance()) {
                case LOW -> ClientConfig.Performance.MEDIUM;
                case MEDIUM -> ClientConfig.Performance.HIGH;
                case HIGH -> ClientConfig.Performance.ULTRA;
                case ULTRA, CUSTOM -> ClientConfig.Performance.LOW;
            });
            b.setMessage(modeName());
            changed.run();
        }).tooltip(Tooltip.create(Component.translatable(KEY + "performance.tip"))).bounds(x, y, width, 20).build();
    }

    private static Component modeName() {
        return Component.translatable("options.generic_value", Component.translatable(KEY + "performance"),
                level(ClientConfig.performance()));
    }

    private static Component level(Enum<?> value) {
        return Component.translatable(KEY + "quality." + value.name().toLowerCase(Locale.ROOT));
    }

    @Override
    protected void init() {
        int left = width / 2 - 160;
        int y = 34;
        addRenderableWidget(modeButton(left, y, 320, this::rebuildWidgets));
        y += 34;
        addRenderableWidget(levels(left, y, 158, "quality", new ClientConfig.ModelQuality[]{ClientConfig.ModelQuality.LOW,
                ClientConfig.ModelQuality.MEDIUM, ClientConfig.ModelQuality.HIGH, ClientConfig.ModelQuality.ULTRA},
                ClientConfig.modelQuality(), v -> ClientConfig.put(ClientConfig.MODEL_QUALITY, v)));
        addRenderableWidget(onOff(left + 162, y, "pixels", ClientConfig.ledPixels(), v -> ClientConfig.put(ClientConfig.LED_PIXELS, v)));
        y += 24;
        addRenderableWidget(onOff(left, y, "beam", ClientConfig.projectorBeam(), v -> ClientConfig.put(ClientConfig.PROJECTOR_BEAM, v)));
        addRenderableWidget(levels(left + 162, y, 158, "beam_detail", ClientConfig.Detail.values(), ClientConfig.beamDetail(),
                v -> ClientConfig.put(ClientConfig.BEAM_DETAIL, v))).active = ClientConfig.projectorBeam();
        y += 24;
        addRenderableWidget(levels(left, y, 320, "shadows", ClientConfig.Detail.values(), ClientConfig.shadowDetail(),
                v -> ClientConfig.put(ClientConfig.SHADOW_DETAIL, v)));
        y += 34;
        addRenderableWidget(Button.builder(Component.translatable("gui.done"), b -> onClose())
                .bounds(width / 2 - 78, y, 156, 20).build());
    }

    private <T extends Enum<T>> CycleButton<T> levels(int x, int y, int w, String key, T[] values, T now, Consumer<T> set) {
        return CycleButton.<T>builder(PerformanceScreen::level)
                .withValues(values)
                .withInitialValue(now)
                .withTooltip(v -> Tooltip.create(Component.translatable(KEY + key + ".tip")))
                .create(x, y, w, 20, Component.translatable(KEY + key), (b, v) -> change(() -> set.accept(v)));
    }

    private CycleButton<Boolean> onOff(int x, int y, String key, boolean now, Consumer<Boolean> set) {
        return CycleButton.onOffBuilder(now)
                .withTooltip(v -> Tooltip.create(Component.translatable(KEY + key + ".tip")))
                .create(x, y, 158, 20, Component.translatable(KEY + key), (b, v) -> change(() -> set.accept(v)));
    }

    private void change(Runnable set) {
        ClientConfig.customise(set);
        rebuildWidgets();
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        renderBackground(graphics);
        graphics.drawCenteredString(font, title, width / 2, 8, 0xFFFFFF);
        super.render(graphics, mouseX, mouseY, partialTick);
    }

    @Override
    public void onClose() {
        if (minecraft != null) {
            minecraft.setScreen(parent);
        }
    }
}
