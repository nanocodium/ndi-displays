package dev.nano.ndidisplays.testkit;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.util.FormattedCharSequence;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.List;

/** Draws a menu once and writes down where every piece of text landed, to find text on text. */
final class TextProbe extends GuiGraphics {

    private record Line(String text, float x0, float y0, float x1, float y1) {

        boolean touches(Line o) {
            return x0 < o.x1 - 1 && o.x0 < x1 - 1 && y0 < o.y1 - 1 && o.y0 < y1 - 1;
        }
    }

    private final List<Line> lines = new ArrayList<>();

    private TextProbe(Minecraft mc) {
        super(mc, mc.renderBuffers().bufferSource());
    }

    private void note(String text, float x, float y, float width) {
        if (text.isBlank()) {
            return;
        }
        Vector3f a = pose().last().pose().transformPosition(new Vector3f(x, y, 0));
        // capitals and digits are seven high
        Vector3f b = pose().last().pose().transformPosition(new Vector3f(x + width, y + 8, 0));
        lines.add(new Line(text, a.x, a.y, b.x, b.y));
    }

    @Override
    public int drawString(Font font, String text, float x, float y, int colour, boolean shadow) {
        if (text != null) {
            note(text, x, y, font.width(text));
        }
        return super.drawString(font, text, x, y, colour, shadow);
    }

    @Override
    public int drawString(Font font, FormattedCharSequence text, float x, float y, int colour, boolean shadow) {
        StringBuilder plain = new StringBuilder();
        text.accept((at, style, point) -> {
            plain.appendCodePoint(point);
            return true;
        });
        note(plain.toString(), x, y, font.width(text));
        return super.drawString(font, text, x, y, colour, shadow);
    }

    /** What collides in the open menu, in words. Call on the render thread. */
    static List<String> collisions(Screen screen) {
        TextProbe probe = new TextProbe(Minecraft.getInstance());
        screen.render(probe, -100, -100, 0);
        probe.flush();
        List<AbstractWidget> widgets = new ArrayList<>();
        for (var child : screen.children()) {
            if (child instanceof AbstractWidget w && w.visible) {
                widgets.add(w);
            }
        }
        List<Line> free = new ArrayList<>();
        List<String> out = new ArrayList<>();
        for (Line l : probe.lines) {
            boolean label = false;
            for (AbstractWidget w : widgets) {
                float cx = (l.x0 + l.x1) / 2;
                float cy = (l.y0 + l.y1) / 2;
                boolean inside = cx >= w.getX() && cx <= w.getX() + w.getWidth() && cy >= w.getY() && cy <= w.getY() + w.getHeight();
                if (inside && l.text.length() > 0) {
                    label = true;
                } else if (l.touches(new Line("", w.getX(), w.getY(), w.getX() + w.getWidth(), w.getY() + w.getHeight()))) {
                    // a control's own label is cut off at its edges
                    boolean own = widgets.stream().anyMatch(o -> l.text.equals(o.getMessage().getString()));
                    if (!own) {
                        out.add("text '" + l.text + "' runs into the control '" + w.getMessage().getString() + "'");
                    }
                }
            }
            if (!label) {
                free.add(l);
            }
            if (l.x0 < 0 || l.y0 < 0 || l.x1 > screen.width + 1 || l.y1 > screen.height + 1) {
                if (!label) {
                    out.add("text '" + l.text + "' runs off the window");
                }
            }
        }
        for (int i = 0; i < free.size(); i++) {
            for (int j = i + 1; j < free.size(); j++) {
                if (free.get(i).touches(free.get(j))) {
                    out.add("text '" + free.get(i).text + "' overlaps text '" + free.get(j).text + "'");
                }
            }
        }
        return out;
    }
}
