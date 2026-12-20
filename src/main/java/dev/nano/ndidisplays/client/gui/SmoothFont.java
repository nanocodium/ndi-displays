package dev.nano.ndidisplays.client.gui;

import dev.nano.ndidisplays.NdiDisplays;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.font.FontSet;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.FormattedCharSequence;
import net.minecraftforge.fml.util.ObfuscationReflectionHelper;
import org.joml.Matrix4f;

import java.util.function.Function;

/**
 * The smooth, anti-aliased letters of this mod's menus and of the computer's desktop.
 *
 * Minecraft samples its letters without filtering, so they only stay smooth when one texel lands on
 * one pixel. tools/os/art.py writes the same font at several densities, and this picks the one that
 * fits the size the text is about to be drawn at. Letters the font lacks come from Minecraft's.
 */
public final class SmoothFont extends Font {

    private static final int[] DENSITIES = {1, 2, 3, 4, 6, 8, 9, 12, 18};
    private static SmoothFont menus;

    private final float[] density;

    public SmoothFont() {
        this(new float[]{2}, ObfuscationReflectionHelper.getPrivateValue(Font.class, Minecraft.getInstance().font, "f_92713_"));
    }

    private SmoothFont(float[] density, Function<ResourceLocation, FontSet> all) {
        super(asked -> {
            int use = DENSITIES[DENSITIES.length - 1];
            for (int d : DENSITIES) {
                if (d >= density[0] - 0.05F) {
                    use = d;
                    break;
                }
            }
            return all.apply(new ResourceLocation(NdiDisplays.MODID, "os_" + use));
        }, false);
        this.density = density;
    }

    /** The one the menus share, set up for the window's GUI scale. */
    public static SmoothFont menus() {
        if (menus == null) {
            menus = new SmoothFont();
        }
        menus.setDensity((float) Minecraft.getInstance().getWindow().getGuiScale());
        return menus;
    }

    /** How many pixels one unit of the layout covers. Flush what was drawn before changing it. */
    public void setDensity(float pixels) {
        density[0] = pixels;
    }

    /** Draws at a size of its own, kept sharp; x and y are where its top left corner goes. */
    void draw(GuiGraphics g, FormattedCharSequence text, float x, float y, float scale, int colour) {
        float gui = (float) Minecraft.getInstance().getWindow().getGuiScale();
        g.flush();
        setDensity(gui * scale);
        g.pose().pushPose();
        g.pose().translate(Math.round(x * gui) / gui, Math.round(y * gui) / gui, 0);
        g.pose().scale(scale, scale, 1);
        g.drawString(this, text, 0, 0, colour, false);
        g.pose().popPose();
        g.flush();
        setDensity(gui);
    }

    // A shadow only blurs letters this fine.

    @Override
    public int drawInBatch(String text, float x, float y, int colour, boolean shadow, Matrix4f pose,
                           MultiBufferSource buffers, DisplayMode mode, int background, int light, boolean bidi) {
        return super.drawInBatch(text, x, y, colour, false, pose, buffers, mode, background, light, bidi);
    }

    @Override
    public int drawInBatch(FormattedCharSequence text, float x, float y, int colour, boolean shadow, Matrix4f pose,
                           MultiBufferSource buffers, DisplayMode mode, int background, int light) {
        return super.drawInBatch(text, x, y, colour, false, pose, buffers, mode, background, light);
    }
}
