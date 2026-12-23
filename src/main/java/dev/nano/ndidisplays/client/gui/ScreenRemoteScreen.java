package dev.nano.ndidisplays.client.gui;

import com.mojang.blaze3d.platform.InputConstants;
import dev.nano.ndidisplays.block.ProjectionScreenBlockEntity;
import dev.nano.ndidisplays.block.ProjectionScreenBlockEntity.Motor;
import dev.nano.ndidisplays.net.NetworkHandler;
import dev.nano.ndidisplays.net.ScreenMotorPacket;
import net.minecraft.Util;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractButton;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;

import java.util.List;
import java.util.Locale;

import static dev.nano.ndidisplays.client.gui.HoistRemoteScreen.disc;
import static dev.nano.ndidisplays.client.gui.HoistRemoteScreen.roundRect;
import static dev.nano.ndidisplays.client.gui.HoistRemoteScreen.triangleV;

/** The projection screens' handset, held up: three keys, and a choice of one paired screen or all of them. */
public class ScreenRemoteScreen extends NdiScreen {

    private static final int W = 124;
    private static final int H = 268;

    private final List<BlockPos> screens;
    /** Index of the screen the keys work, or -1 for every one. */
    private int channel = -1;
    private long sentAt = -1000L;

    public ScreenRemoteScreen(List<BlockPos> screens) {
        super(Component.translatable("item.ndidisplays.screen_remote"));
        this.screens = screens;
    }

    @Override
    protected boolean hasPanel() {
        return false;
    }

    @Override
    protected void init() {
        int x = width / 2 - W / 2;
        int y = height / 2 - H / 2;
        addRenderableWidget(new Key(x + 27, y + 92, Motor.UP));
        addRenderableWidget(new Key(x + 27, y + 138, Motor.STOP));
        addRenderableWidget(new Key(x + 27, y + 184, Motor.DOWN));
        if (screens.size() > 1) {
            addRenderableWidget(Button.builder(Component.literal("<"), b -> turn(-1)).bounds(x + 12, y + 234, 20, 18).build());
            addRenderableWidget(Button.builder(Component.literal(">"), b -> turn(1)).bounds(x + W - 32, y + 234, 20, 18).build());
        }
    }

    private void turn(int by) {
        channel = Math.floorMod(channel + 1 + by, screens.size() + 1) - 1;
    }

    private List<BlockPos> selected() {
        return channel < 0 ? screens : List.of(screens.get(channel));
    }

    private void press(Motor motor) {
        sentAt = Util.getMillis();
        for (BlockPos pos : selected()) {
            NetworkHandler.CHANNEL.sendToServer(new ScreenMotorPacket(pos, motor.ordinal()));
        }
    }

    @Override
    public boolean keyPressed(int key, int scan, int modifiers) {
        Motor motor = switch (key) {
            case InputConstants.KEY_UP -> Motor.UP;
            case InputConstants.KEY_DOWN -> Motor.DOWN;
            case InputConstants.KEY_SPACE -> Motor.STOP;
            default -> null;
        };
        if (motor != null) {
            press(motor);
            return true;
        }
        if (minecraft != null && minecraft.options.keyInventory.matches(key, scan)) {
            onClose();
            return true;
        }
        return super.keyPressed(key, scan, modifiers);
    }

    private ProjectionScreenBlockEntity find(BlockPos pos) {
        return minecraft != null && minecraft.level != null && minecraft.level.isLoaded(pos)
                && minecraft.level.getBlockEntity(pos) instanceof ProjectionScreenBlockEntity screen ? screen : null;
    }

    static Component status(ProjectionScreenBlockEntity screen) {
        if (screen.isMoving()) {
            return Component.translatable(screen.motor() == Motor.DOWN ? "gui.ndidisplays.screen.going_down"
                    : "gui.ndidisplays.screen.going_up", percent(screen));
        }
        return screen.isUp() ? Component.translatable("gui.ndidisplays.screen.is_up")
                : screen.isDown() ? Component.translatable("gui.ndidisplays.screen.is_down")
                : Component.translatable("gui.ndidisplays.screen.stopped", percent(screen));
    }

    private static int percent(ProjectionScreenBlockEntity screen) {
        return Math.round(screen.out(0.0F) / screen.travel() * 100.0F);
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        renderBackground(g);
        int x = width / 2 - W / 2;
        int y = height / 2 - H / 2;
        roundRect(g, x + 3, y + 4, W, H, 0x60000000, 16);
        roundRect(g, x, y, W, H, 0xFF3A3F46, 16);
        roundRect(g, x + 1, y + 1, W - 2, H - 2, 0xFF1A1C20, 15);
        roundRect(g, x + 5, y + 5, W - 10, H - 10, 0xFF22252A, 12);

        // transmit lamp
        boolean sending = Util.getMillis() - sentAt < 300L;
        disc(g, x + W / 2, y + 15, 3, 0xFF08090A);
        disc(g, x + W / 2, y + 15, 2, sending ? 0xFFFF4038 : 0xFF4A1512);

        roundRect(g, x + 12, y + 26, W - 24, 52, 0xFF3A3D42, 4);
        roundRect(g, x + 13, y + 27, W - 26, 50, 0xFF0D1114, 4);
        Component name = channel < 0
                ? Component.translatable("gui.ndidisplays.screen.all", screens.size())
                : Component.translatable("gui.ndidisplays.screen.one", channel + 1);
        centredToFit(g, name, y + 33, W - 34, 0xFF35C4DC);
        List<BlockPos> chosen = selected();
        ProjectionScreenBlockEntity shown = null;
        int heard = 0;
        for (BlockPos pos : chosen) {
            ProjectionScreenBlockEntity screen = find(pos);
            if (screen != null) {
                heard++;
                shown = shown == null || !shown.isMoving() && screen.isMoving() ? screen : shown;
            }
        }
        centredToFit(g, shown == null ? Component.translatable("item.ndidisplays.screen_remote.no_signal") : status(shown),
                y + 47, W - 34, shown == null ? 0xFFFF7060 : 0xFFD8DEE4);
        Component below = chosen.size() > 1 ? Component.translatable("gui.ndidisplays.screen.in_range", heard, chosen.size())
                : Component.literal(chosen.get(0).toShortString());
        centredToFit(g, below, y + 61, W - 34, 0xFF7C848C);

        super.render(g, mouseX, mouseY, partialTick);
        if (screens.size() > 1) {
            centredToFit(g, Component.translatable("gui.ndidisplays.screen.channel"), y + 239, W - 70, 0xFF9AA4AC);
        }
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    /** A rubber key with nothing on it but its mark. */
    private final class Key extends AbstractButton {

        private final Motor motor;

        Key(int x, int y, Motor motor) {
            super(x, y, 70, 38, Component.translatable("gui.ndidisplays.screen." + motor.name().toLowerCase(Locale.ROOT)));
            this.motor = motor;
        }

        @Override
        public void onPress() {
            press(motor);
        }

        @Override
        protected void renderWidget(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
            int x = getX();
            int y = getY();
            roundRect(g, x, y, width, height, isHoveredOrFocused() ? ACCENT : 0xFF454B53, 9);
            roundRect(g, x + 1, y + 1, width - 2, height - 2, isHoveredOrFocused() ? 0xFF343A42 : 0xFF2B3037, 8);
            g.fill(x + 9, y + 2, x + width - 9, y + 3, 0x30FFFFFF);
            int cx = x + width / 2;
            int cy = y + height / 2;
            if (motor == Motor.STOP) {
                g.fill(cx - 6, cy - 6, cx + 6, cy + 6, 0xFFE8EDF1);
            } else {
                triangleV(g, cx, cy, 9, 11, motor == Motor.UP, 0xFFE8EDF1);
            }
        }

        @Override
        protected void updateWidgetNarration(NarrationElementOutput output) {
            defaultButtonNarrationText(output);
        }
    }
}
