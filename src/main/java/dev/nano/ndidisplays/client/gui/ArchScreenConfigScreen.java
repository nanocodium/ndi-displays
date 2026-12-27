package dev.nano.ndidisplays.client.gui;

import dev.nano.ndidisplays.block.ArchScreenBlockEntity;
import dev.nano.ndidisplays.client.ndi.NdiManager;
import dev.nano.ndidisplays.compat.concertstage.CscRoofs;
import dev.nano.ndidisplays.net.NetworkHandler;
import dev.nano.ndidisplays.net.UpdateArchScreenConfigPacket;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.CycleButton;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;

import java.util.function.DoubleConsumer;

import static dev.nano.ndidisplays.client.gui.CurvedScreenConfigScreen.fmtMetres;
import static dev.nano.ndidisplays.client.gui.CurvedScreenConfigScreen.fmtSigned;
import static dev.nano.ndidisplays.client.gui.CurvedScreenConfigScreen.snapMetres;

/**
 * Arched screen configuration: the usual processor settings plus the span and rise of the arch,
 * where it sits from the mount, and a key that takes all of that from the nearest arched roof.
 */
public class ArchScreenConfigScreen extends NdiScreen {

    private final ArchScreenBlockEntity screen;

    private String source;
    private int pxPerBlock;
    private float brightness;
    private int pattern;
    private float span;
    private float rise;
    private float bandHeight;
    private boolean filled;
    private float sideOffset;
    private float upOffset;
    private float outOffset;
    private Direction facing;
    private boolean hideMount;
    private Component matchLabel = Component.translatable("gui.ndidisplays.arch.match");

    private EditBox sourceBox;
    private NdiSourcePicker picker;

    public ArchScreenConfigScreen(ArchScreenBlockEntity screen) {
        super(Component.translatable("gui.ndidisplays.arch.title"));
        this.screen = screen;
        watchBlock(this.screen);
        this.source = screen.getSourceName();
        this.pxPerBlock = CurvedScreenConfigScreen.closestPreset(screen.getPixelsPerBlock());
        this.brightness = screen.getBrightness();
        this.pattern = screen.getTestPattern();
        this.span = screen.getSpan();
        this.rise = screen.getRise();
        this.bandHeight = screen.getBandHeight();
        this.filled = screen.isFilled();
        this.sideOffset = screen.getSideOffset();
        this.upOffset = screen.getUpOffset();
        this.outOffset = screen.getOutOffset();
        this.facing = screen.getFacing();
        this.hideMount = screen.isMountHidden();
    }

    @Override
    protected void init() {
        int cx = width / 2;
        int left = cx - 132;
        int right = left + 134;
        int y = 30;

        sourceBox = new EditBox(font, left, y, 264, 18, Component.translatable("gui.ndidisplays.source"));
        sourceBox.setMaxLength(ArchScreenBlockEntity.MAX_SOURCE_NAME);
        sourceBox.setValue(source);
        sourceBox.setResponder(value -> source = value);
        addRenderableWidget(sourceBox);
        y += 22;

        picker = new NdiSourcePicker(3, this::addRenderableWidget, this::removeWidget, name -> {
            source = name;
            sourceBox.setValue(name);
        });
        picker.init(left, y);
        y += picker.height() + 12;

        addRenderableWidget(CycleButton.<Integer>builder(px ->
                        Component.literal(CurvedScreenConfigScreen.pitchLabel(px)))
                .withValues(CurvedScreenConfigScreen.boxed(CurvedScreenConfigScreen.PX_PER_BLOCK_PRESETS))
                .withInitialValue(pxPerBlock)
                .displayOnlyValue()
                .create(left, y, 130, 18, Component.translatable("gui.ndidisplays.pitch"),
                        (btn, val) -> pxPerBlock = val));
        addRenderableWidget(CycleButton.<Integer>builder(idx -> CurvedScreenConfigScreen.PATTERN_NAMES[idx])
                .withValues(CurvedScreenConfigScreen.range(CurvedScreenConfigScreen.PATTERN_NAMES.length))
                .withInitialValue(pattern)
                .displayOnlyValue()
                .create(right, y, 130, 18, Component.translatable("gui.ndidisplays.pattern"),
                        (btn, val) -> pattern = val));
        y += 22;

        size(left, y, "Span", span, ArchScreenBlockEntity.MIN_SPAN, ArchScreenBlockEntity.MAX_SPAN,
                v -> span = (float) v);
        size(right, y, "Rise", rise, ArchScreenBlockEntity.MIN_RISE, ArchScreenBlockEntity.MAX_RISE,
                v -> rise = (float) v);
        y += 22;

        size(left, y, "Height", bandHeight, ArchScreenBlockEntity.MIN_HEIGHT, ArchScreenBlockEntity.MAX_HEIGHT,
                v -> bandHeight = (float) v);
        addRenderableWidget(new CurvedScreenConfigScreen.FloatSlider(right, y, 130, brightness, 0.05, 1.0,
                v -> brightness = (float) v,
                v -> String.format("Brightness: %d%%", Math.round(v * 100))));
        y += 22;

        addRenderableWidget(CycleButton.<Boolean>builder(val -> val
                        ? Component.translatable("gui.ndidisplays.arch.filled")
                        : Component.translatable("gui.ndidisplays.arch.band"))
                .withValues(Boolean.FALSE, Boolean.TRUE)
                .withInitialValue(filled)
                .displayOnlyValue()
                .create(left, y, 130, 18, Component.translatable("gui.ndidisplays.arch.shape"),
                        (btn, val) -> filled = val));
        Button match = addRenderableWidget(Button.builder(matchLabel, b -> match())
                .bounds(right, y, 130, 18).build());
        match.active = CscRoofs.available();
        y += 22;

        addRenderableWidget(Button.builder(Component.translatable("gui.ndidisplays.screen_dmx.open"), b ->
                        minecraft.setScreen(new ScreenDmxSlotsScreen(screen, this)))
                .bounds(left, y, 130, 18).build());
        addRenderableWidget(Button.builder(Component.translatable("gui.ndidisplays.processor.open"), b ->
                        minecraft.setScreen(new VideoProcessorScreen(this, screen.getBlockPos(),
                                source.trim(), screen.crop())))
                .bounds(right, y, 130, 18).build());
        y += 22;

        addRenderableWidget(CycleButton.<Boolean>builder(val -> val
                        ? Component.translatable("gui.ndidisplays.curved.mount_hidden")
                        : Component.translatable("gui.ndidisplays.curved.mount_shown"))
                .withValues(Boolean.FALSE, Boolean.TRUE)
                .withInitialValue(hideMount)
                .displayOnlyValue()
                .create(left, y, 130, 18, Component.translatable("gui.ndidisplays.curved.mount"),
                        (btn, val) -> hideMount = val));
        offset(right, y, "Forward", outOffset, v -> outOffset = (float) v);
        y += 22;

        offset(left, y, "Height offset", upOffset, v -> upOffset = (float) v);
        offset(right, y, "Side offset", sideOffset, v -> sideOffset = (float) v);
        y += 28;

        addRenderableWidget(Button.builder(Component.translatable("gui.ndidisplays.winch.apply"), b -> apply())
                .bounds(cx - 132, y, 130, 20).build());
        addRenderableWidget(Button.builder(Component.translatable("gui.cancel"), b -> onClose())
                .bounds(cx + 2, y, 130, 20).build());
    }

    /** A length on a logarithmic slider, so that small sizes stay easy to set. */
    private void size(int x, int y, String name, float value, float min, float max, DoubleConsumer out) {
        addRenderableWidget(new CurvedScreenConfigScreen.FloatSlider(x, y, 130, Math.log(value),
                Math.log(min), Math.log(max),
                v -> out.accept(snapMetres(Math.exp(v), min, max)),
                v -> name + ": " + fmtMetres(snapMetres(Math.exp(v), min, max)) + " m"));
    }

    /** A distance from the mount, either way, fine around zero. */
    private void offset(int x, int y, String name, float value, DoubleConsumer out) {
        double end = Math.sqrt(ArchScreenBlockEntity.MAX_OFFSET);
        addRenderableWidget(new CurvedScreenConfigScreen.FloatSlider(x, y, 130,
                Math.copySign(Math.sqrt(Math.abs(value)), value), -end, end,
                v -> out.accept(signedSquare(v)),
                v -> name + ": " + fmtSigned(signedSquare(v)) + " m"));
    }

    private static float signedSquare(double v) {
        float metres = snapMetres(v * v, 0.0F, ArchScreenBlockEntity.MAX_OFFSET);
        return v < 0 ? -metres : metres;
    }

    /** Takes size and place from the nearest arched roof; nothing is sent before Apply. */
    private void match() {
        CscRoofs.Fit fit = CscRoofs.nearest(screen.getLevel(), screen.getBlockPos(), facing);
        if (fit == null) {
            matchLabel = Component.translatable("gui.ndidisplays.arch.no_roof");
        } else {
            span = fit.span();
            rise = fit.rise();
            bandHeight = fit.height();
            sideOffset = fit.side();
            upOffset = fit.up();
            outOffset = fit.out();
            facing = fit.facing();
            matchLabel = Component.translatable("gui.ndidisplays.arch.matched");
        }
        rebuildWidgets();
    }

    private void apply() {
        NetworkHandler.CHANNEL.sendToServer(new UpdateArchScreenConfigPacket(
                screen.getBlockPos(), sourceBox.getValue().trim(), pxPerBlock, brightness, pattern,
                span, rise, bandHeight, filled, sideOffset, upOffset, outOffset, facing, hideMount));
        onClose();
    }

    @Override
    public void tick() {
        super.tick();
        if (picker != null) {
            picker.tick();
        }
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double delta) {
        if (picker != null && picker.mouseScrolled(mouseX, mouseY, delta)) {
            return true;
        }
        return super.mouseScrolled(mouseX, mouseY, delta);
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        renderBackground(graphics);
        CurvedScreenConfigScreen.drawNativeResolution(graphics, font, width / 2 - 132,
                dev.nano.ndidisplays.block.NativeResolution.of(screen),
                sourceBox == null ? source : sourceBox.getValue(), height - 48);
        super.render(graphics, mouseX, mouseY, partialTick);
        int left = width / 2 - 132;
        graphics.drawCenteredString(font, title, width / 2, 8, 0xFFFFFF);
        graphics.drawString(font, NdiManager.getStatus(), left, height - 16,
                NdiManager.isAvailable() ? 0x60D060 : 0xE06060);
        if (picker != null) {
            picker.renderScrollbar(graphics);
        }
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
