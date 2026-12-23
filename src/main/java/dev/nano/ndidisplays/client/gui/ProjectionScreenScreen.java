package dev.nano.ndidisplays.client.gui;

import dev.nano.ndidisplays.block.ProjectionScreenBlockEntity;
import dev.nano.ndidisplays.block.ProjectionScreenBlockEntity.Motor;
import dev.nano.ndidisplays.net.NetworkHandler;
import dev.nano.ndidisplays.net.ScreenMotorPacket;
import dev.nano.ndidisplays.net.ScreenSetupPacket;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractSliderButton;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.CycleButton;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.Vec3;

import java.util.List;
import java.util.Locale;
import java.util.function.DoubleConsumer;
import java.util.function.DoubleFunction;

/** What an installer sets on a motorised screen: its size, its lower limit and its speed. Changes apply at once. */
public class ProjectionScreenScreen extends NdiScreen {

    private record Shape(String name, float ratio) {
    }

    private static final List<Shape> SHAPES = List.of(new Shape("16:9", 16 / 9F), new Shape("16:10", 1.6F),
            new Shape("4:3", 4 / 3F), new Shape("1:1", 1.0F), new Shape("1.85:1", 1.85F), new Shape("2.39:1", 2.39F),
            new Shape("32:9", 32 / 9F), new Shape("9:16", 9 / 16F));
    /** Where a stage hand would stop the bar: about the height of a table. */
    private static final double ABOVE_FLOOR = 1.0;

    private final ProjectionScreenBlockEntity screen;
    private float across;
    private Shape shape;
    private float drop;
    private float speed;
    private boolean changed;

    public ProjectionScreenScreen(ProjectionScreenBlockEntity screen) {
        super(Component.translatable("block.ndidisplays.projection_screen"));
        this.screen = screen;
        watchBlock(screen);
        across = screen.pictureWidth();
        drop = screen.drop();
        speed = screen.speed();
        shape = SHAPES.stream().min(java.util.Comparator.comparingDouble(s -> Math.abs(s.ratio - screen.aspect()))).orElseThrow();
    }

    @Override
    protected void init() {
        int left = width / 2 - 130;
        int y = 34;
        addRenderableWidget(new Setting(left, y, 260, ProjectionScreenBlockEntity.MIN_WIDTH, ProjectionScreenBlockEntity.MAX_WIDTH,
                0.25, across, "gui.ndidisplays.screen.width", v -> String.format(Locale.ROOT, "%.2f m", v), v -> across = (float) v));
        y += 24;
        addRenderableWidget(CycleButton.<Shape>builder(s -> Component.literal(s.name)).withValues(SHAPES).withInitialValue(shape)
                .create(left, y, 128, 20, Component.translatable("gui.ndidisplays.projector.aspect"), (b, s) -> {
                    shape = s;
                    changed = true;
                }));
        addRenderableWidget(new Setting(left + 132, y, 128, ProjectionScreenBlockEntity.MIN_SPEED, ProjectionScreenBlockEntity.MAX_SPEED,
                0.05, speed, "gui.ndidisplays.screen.speed", v -> String.format(Locale.ROOT, "%.2f m/s", v), v -> speed = (float) v));
        y += 24;
        addRenderableWidget(new Setting(left, y, 260, 0.0, ProjectionScreenBlockEntity.MAX_DROP,
                0.05, drop, "gui.ndidisplays.screen.drop", v -> String.format(Locale.ROOT, "%.2f m", v), v -> drop = (float) v));
        y += 24;
        addRenderableWidget(Button.builder(Component.translatable("gui.ndidisplays.screen.floor"), b -> {
            double floor = floor();
            if (!Double.isNaN(floor)) {
                double room = screen.getBlockPos().getY() + ProjectionScreenBlockEntity.SLOT_Y - floor - ABOVE_FLOOR;
                drop = (float) Mth.clamp(room - across / shape.ratio - 2.0 * ProjectionScreenBlockEntity.BORDER,
                        0.0, ProjectionScreenBlockEntity.MAX_DROP);
                changed = true;
                rebuildWidgets();
            }
        }).bounds(left, y, 260, 20).build());
        y += 34;
        Motor[] keys = {Motor.UP, Motor.STOP, Motor.DOWN};
        for (int i = 0; i < 3; i++) {
            Motor key = keys[i];
            addRenderableWidget(Button.builder(Component.translatable("gui.ndidisplays.screen." + key.name().toLowerCase(Locale.ROOT)),
                    b -> NetworkHandler.CHANNEL.sendToServer(new ScreenMotorPacket(screen.getBlockPos(), key.ordinal())))
                    .bounds(left + i * 88, y, 84, 24).build());
        }
        addRenderableWidget(Button.builder(Component.translatable("gui.done"), b -> onClose())
                .bounds(left + 66, y + 104, 128, 20).build());
    }

    /** The top of whatever is under the screen, or NaN. */
    private double floor() {
        if (screen.getLevel() == null || minecraft == null || minecraft.player == null) {
            return Double.NaN;
        }
        Vec3 from = screen.world(0.0, 0.6, screen.clothZ());
        var hit = screen.getLevel().clip(new ClipContext(from, from.subtract(0.0, 48.0, 0.0),
                ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, minecraft.player));
        return hit.getType() == net.minecraft.world.phys.HitResult.Type.MISS ? Double.NaN : hit.getLocation().y;
    }

    @Override
    public void tick() {
        super.tick();
        send();
    }

    private void send() {
        if (changed) {
            changed = false;
            NetworkHandler.CHANNEL.sendToServer(new ScreenSetupPacket(screen.getBlockPos(), across, shape.ratio, drop, speed));
        }
    }

    @Override
    public void onClose() {
        send();
        super.onClose();
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        renderBackground(g);
        super.render(g, mouseX, mouseY, partialTick);
        g.drawCenteredString(font, title, width / 2, 8, 0xFFFFFF);
        float high = across / shape.ratio;
        int y = 174;
        line(g, y, Component.translatable("gui.ndidisplays.screen.picture", metres(across), metres(high),
                Math.round(Math.hypot(across, high) / 0.0254)), 0xFFC0C8D0);
        line(g, y + 14, ScreenRemoteScreen.status(screen), 0xFFC0C8D0);
        double floor = floor();
        if (!Double.isNaN(floor)) {
            double clear = screen.getBlockPos().getY() + ProjectionScreenBlockEntity.SLOT_Y - drop - high
                    - 2.0 * ProjectionScreenBlockEntity.BORDER - 0.05 - floor;
            line(g, y + 28, clear < 0.0 ? Component.translatable("gui.ndidisplays.screen.too_long", metres(-clear))
                    : Component.translatable("gui.ndidisplays.screen.clearance", metres(clear)), clear < 0.0 ? 0xFFFF7060 : 0xFFC0C8D0);
        }
        line(g, y + 46, Component.translatable("gui.ndidisplays.screen.redstone"), 0xFF8A949E);
    }

    private void line(GuiGraphics g, int y, Component text, int colour) {
        centredToFit(g, text, y, 280, colour);
    }

    private static String metres(double v) {
        return String.format(Locale.ROOT, "%.2f", v);
    }

    private final class Setting extends AbstractSliderButton {
        private final double min;
        private final double max;
        private final double step;
        private final String key;
        private final DoubleFunction<String> format;
        private final DoubleConsumer out;

        Setting(int x, int y, int w, double min, double max, double step, double now, String key,
                DoubleFunction<String> format, DoubleConsumer out) {
            super(x, y, w, 20, Component.empty(), (Mth.clamp(now, min, max) - min) / (max - min));
            this.min = min;
            this.max = max;
            this.step = step;
            this.key = key;
            this.format = format;
            this.out = out;
            updateMessage();
        }

        private double actual() {
            return Mth.clamp(Math.round((min + value * (max - min)) / step) * step, min, max);
        }

        @Override
        protected void updateMessage() {
            setMessage(Component.translatable(key, format.apply(actual())));
        }

        @Override
        protected void applyValue() {
            out.accept(actual());
            changed = true;
        }
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
