package dev.nano.ndidisplays.client.gui;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractSliderButton;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.CycleButton;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.Renderable;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraftforge.fml.util.ObfuscationReflectionHelper;

import java.lang.reflect.Field;
import java.util.Set;

/**
 * The look every menu of this mod shares: one dark panel with a title bar, flat keys, sliders that
 * fill up, and a lamp on every switch.
 *
 * Widgets stay vanilla ones. Each draws itself first, which keeps its hover, tooltip and narration
 * working, and is then painted over.
 */
public abstract class NdiScreen extends Screen {

    public static final int ACCENT = 0xFF35C4DC;
    public static final int PANEL = 0xF0121519;
    public static final int HEADER = 0xFF1B2027;
    public static final int EDGE = 0xFF2E353E;
    private static final int KEY = 0xFF232930;
    private static final int KEY_HOVER = 0xFF2F3841;
    private static final int KEY_OFF = 0xFF171A1F;
    private static final int KEY_MAIN = 0xFF146A7A;
    private static final int KEY_MAIN_HOVER = 0xFF1A8598;
    private static final int TEXT = 0xFFE6EBEF;
    private static final int TEXT_OFF = 0xFF5F6870;
    private static final int LAMP_ON = 0xFF46E070;
    private static final int LAMP_OFF = 0xFF4A525A;

    /** The button that finishes a menu stands out. */
    private static final Set<String> MAIN = Set.of("gui.done", "gui.ndidisplays.apply", "gui.ndidisplays.winch.apply");
    private static final Field SLIDER_VALUE =
            ObfuscationReflectionHelper.findField(AbstractSliderButton.class, "f_93577_");
    /** Labels shrink this far to fit their key; longer ones scroll. */
    private static final float LEAST_SCALE = 0.6F;
    private static final int LEAST_WIDTH = 440;
    private static final int LEAST_HEIGHT = 330;
    private static final int LEAST_HALF_WIDTH = 150;

    /** The block this screen configures; the screen closes once it is broken or replaced. */
    @javax.annotation.Nullable
    private net.minecraft.world.level.block.entity.BlockEntity watched;

    protected final void watchBlock(net.minecraft.world.level.block.entity.BlockEntity be) {
        this.watched = be;
    }

    /** Closes a settings screen whose block is gone, so Apply cannot hit a replacement block. */
    @net.minecraftforge.fml.common.Mod.EventBusSubscriber(modid = dev.nano.ndidisplays.NdiDisplays.MODID,
            value = net.minecraftforge.api.distmarker.Dist.CLIENT)
    public static final class BlockWatcher {
        private BlockWatcher() {
        }

        @net.minecraftforge.eventbus.api.SubscribeEvent
        public static void onClientTick(net.minecraftforge.event.TickEvent.ClientTickEvent event) {
            if (event.phase != net.minecraftforge.event.TickEvent.Phase.END) {
                return;
            }
            Minecraft mc = Minecraft.getInstance();
            if (!(mc.screen instanceof NdiScreen screen) || screen.watched == null) {
                return;
            }
            var be = screen.watched;
            // A router in a rack is no block of its own; it is marked removed when it leaves the rack.
            boolean racked = be instanceof dev.nano.ndidisplays.block.NdiRouterBlockEntity router && router.rackSlot() >= 0;
            if (mc.level == null || be.isRemoved() || be.getLevel() != mc.level
                    || !racked && mc.level.getBlockEntity(be.getBlockPos()) != be) {
                screen.watched = null;
                screen.onClose();
            }
        }
    }

    protected NdiScreen(Component title) {
        super(title);
    }

    /** For what a menu draws besides its controls. */
    protected int leastHalfWidth() {
        return LEAST_HALF_WIDTH;
    }

    /** False for the menus that fill the whole window themselves. */
    protected boolean hasPanel() {
        return true;
    }

    /**
     * A menu needs this much room. When the GUI scale leaves less, as "Auto" does on an ordinary
     * 1080p window, it is shown one step smaller rather than with its last buttons off the window.
     */
    public static void makeRoom(net.minecraftforge.client.event.ScreenEvent.Init.Pre event) {
        if (!(event.getScreen() instanceof NdiScreen screen)) {
            return;
        }
        var window = Minecraft.getInstance().getWindow();
        int scale = (int) window.getGuiScale();
        while (scale > 1 && (window.getWidth() / scale < LEAST_WIDTH || window.getHeight() / scale < LEAST_HEIGHT)) {
            scale--;
        }
        if (scale != (int) window.getGuiScale()) {
            window.setGuiScale(scale);
            screen.width = window.getGuiScaledWidth();
            screen.height = window.getGuiScaledHeight();
        }
        screen.font = SmoothFont.menus();
    }

    @Override
    public void removed() {
        super.removed();
        Minecraft mc = Minecraft.getInstance();
        mc.getWindow().setGuiScale(mc.getWindow().calculateScale(mc.options.guiScale().get(), mc.isEnforceUnicode()));
    }

    @Override
    public void renderBackground(GuiGraphics g) {
        if (minecraft == null || minecraft.level == null || !hasPanel()) {
            super.renderBackground(g);
            if (!hasPanel()) {
                return;
            }
        } else {
            g.fillGradient(0, 0, width, height, 0x70000000, 0xA0000000);
        }
        int half = leastHalfWidth();
        for (Renderable r : renderables) {
            if (r instanceof AbstractWidget w && w.visible) {
                half = Math.max(half, Math.max(width / 2 - w.getX(), w.getX() + w.getWidth() - width / 2));
            }
        }
        int x0 = Math.max(0, width / 2 - half - 12);
        int x1 = Math.min(width, width / 2 + half + 12);
        g.fill(x0, 2, x1, height - 2, PANEL);
        g.fill(x0, 2, x1, 22, HEADER);
        g.fill(x0, 22, x1, 23, ACCENT);
        g.renderOutline(x0, 2, x1 - x0, height - 4, EDGE);
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        for (Renderable r : renderables) {
            // vanilla's slider handle is taller than our sliders
            boolean slider = r instanceof AbstractSliderButton w && w.visible;
            if (slider) {
                AbstractWidget w = (AbstractWidget) r;
                g.enableScissor(w.getX(), w.getY(), w.getX() + w.getWidth(), w.getY() + w.getHeight());
            }
            r.render(g, mouseX, mouseY, partialTick);
            if (slider) {
                g.disableScissor();
            }
            if (r instanceof AbstractWidget w && w.visible) {
                // in front: vanilla writes its label slightly forward, and it would show through ours
                g.pose().pushPose();
                g.pose().translate(0, 0, 1);
                paint(g, w);
                g.pose().popPose();
            }
        }
    }

    private static void paint(GuiGraphics g, AbstractWidget w) {
        int x = w.getX();
        int y = w.getY();
        int right = x + w.getWidth();
        int bottom = y + w.getHeight();
        boolean lit = w.active && w.isHoveredOrFocused();
        if (w instanceof EditBox) {
            g.renderOutline(x - 1, y - 1, w.getWidth() + 2, w.getHeight() + 2, w.isFocused() ? ACCENT : EDGE);
            return;
        }
        if (w instanceof AbstractSliderButton slider) {
            int at = x + (int) (value(slider) * (w.getWidth() - 4));
            g.fill(x, y, right, bottom, w.active ? KEY_OFF : 0xFF131518);
            g.fill(x, y, at + 2, bottom, w.active ? KEY_MAIN : KEY_OFF);
            g.fill(at, y, at + 4, bottom, lit ? 0xFFFFFFFF : w.active ? ACCENT : TEXT_OFF);
            g.renderOutline(x, y, w.getWidth(), w.getHeight(), lit ? ACCENT : EDGE);
            Label.draw(g, w, 4);
            return;
        }
        if (w.getClass() != Button.class && !(w instanceof CycleButton<?>)) {
            return;
        }
        boolean main = w.active && w.getMessage().getContents() instanceof TranslatableContents words && MAIN.contains(words.getKey());
        g.fill(x, y, right, bottom, !w.active ? KEY_OFF : main ? lit ? KEY_MAIN_HOVER : KEY_MAIN : lit ? KEY_HOVER : KEY);
        g.renderOutline(x, y, w.getWidth(), w.getHeight(), lit ? ACCENT : EDGE);
        if (w instanceof CycleButton<?> cycle && cycle.getValue() instanceof Boolean on) {
            g.fill(x + 4, bottom - 4, right - 4, bottom - 2, on ? LAMP_ON : LAMP_OFF);
        }
        Label.draw(g, w, 3);
    }

    private static double value(AbstractSliderButton slider) {
        try {
            return SLIDER_VALUE.getDouble(slider);
        } catch (IllegalAccessException e) {
            return 0.0;
        }
    }

    /** A centred line that shrinks rather than run past its width. */
    protected void centredToFit(GuiGraphics g, Component text, int y, int room, int colour) {
        fitted(g, font, text, width / 2.0F, y + 4.0F, Math.min(1.0F, (float) room / Math.max(1, font.width(text))), colour);
    }

    /** The same from the left. */
    protected void textToFit(GuiGraphics g, Component text, int x, int y, int room, int colour) {
        float scale = Math.min(1.0F, (float) room / Math.max(1, font.width(text)));
        fitted(g, font, text, x + font.width(text) * scale / 2.0F, y + 4.0F, scale, colour);
    }

    private static void fitted(GuiGraphics g, Font font, Component text, float cx, float cy, float scale, int colour) {
        SmoothFont.menus().draw(g, text.getVisualOrderText(), cx - font.width(text) * scale / 2.0F, cy - 4.0F * scale, scale, colour);
    }

    /** Only here to reach vanilla's scrolling text, which widgets keep to themselves. */
    private abstract static class Label extends AbstractWidget {

        private Label() {
            super(0, 0, 0, 0, Component.empty());
        }

        static void draw(GuiGraphics g, AbstractWidget w, int margin) {
            Font font = SmoothFont.menus();
            int colour = w.active ? TEXT : TEXT_OFF;
            int room = w.getWidth() - margin * 2;
            int length = font.width(w.getMessage());
            float scale = length <= room ? 1.0F : (float) room / length;
            if (scale < LEAST_SCALE) {
                renderScrollingString(g, font, w.getMessage(), w.getX() + margin, w.getY(),
                        w.getX() + w.getWidth() - margin, w.getY() + w.getHeight(), colour);
                return;
            }
            fitted(g, font, w.getMessage(), w.getX() + w.getWidth() / 2.0F, w.getY() + w.getHeight() / 2.0F, scale, colour);
        }
    }
}
