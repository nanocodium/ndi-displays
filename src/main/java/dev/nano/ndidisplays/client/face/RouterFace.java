package dev.nano.ndidisplays.client.face;

import com.mojang.blaze3d.vertex.PoseStack;
import dev.nano.ndidisplays.block.NdiRouterBlockEntity;
import dev.nano.ndidisplays.client.ndi.NdiManager;
import dev.nano.ndidisplays.client.ndi.TestPatternGenerator;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.network.chat.Component;

import java.util.ArrayList;
import java.util.List;

/** The router's screen and its eight source keys, on the desk unit and on the rack unit. Places from desk.py. */
public final class RouterFace {

    /** Where one router model keeps its screen and keys; across and down as {@link Face#front} counts. */
    public record Layout(Face screen, float x, float y, float w, float h,
                         Face keys, float keyX, float keyY, float stepX, float stepY, int perRow, float half) {
    }

    public static final Layout DESK = new Layout(Face.front(3.78F), 4.95F, 13.725F, 2.6F, 1.35F,
            Face.front(3.70F), 8.05F, 14.02F, 0.62F, 0.72F, 4, 0.24F);

    public static final Layout RACK = new Layout(Face.front(3.04F), 4.95F, 14.87F, 3.1F, 0.86F,
            Face.front(2.98F), 8.8F, 15.30F, 0.56F, 0.0F, 8, 0.22F);

    private static final int KEYS = 8;

    private RouterFace() {
    }

    /** What the keys select: the sources on the network in name order, without the router itself. */
    public static List<String> sources(NdiRouterBlockEntity router) {
        List<String> names = new ArrayList<>(NdiManager.getSourceNames());
        names.removeIf(name -> name.endsWith("(" + router.getEffectiveOutputName() + ")"));
        names.sort(String::compareToIgnoreCase);
        return names;
    }

    private static int selected(NdiRouterBlockEntity router, List<String> sources) {
        String wanted = router.getSourceName().toLowerCase(java.util.Locale.ROOT);
        if (wanted.isBlank()) {
            return -1;
        }
        for (int i = 0; i < sources.size(); i++) {
            if (sources.get(i).toLowerCase(java.util.Locale.ROOT).contains(wanted)) {
                return i;
            }
        }
        return -1;
    }

    /** "STAGE-PC (OBS)" is just "OBS" on a screen this small. */
    public static String brief(String source) {
        int open = source.indexOf(" (");
        return open > 0 && source.endsWith(")") ? source.substring(open + 2, source.length() - 1) : source;
    }

    public static void draw(NdiRouterBlockEntity router, Layout at, PoseStack pose, MultiBufferSource buffers) {
        List<String> sources = sources(router);
        int selected = router.isGenerating() ? -1 : selected(router, sources);

        Face.Pen screen = at.screen.pen(pose, buffers);
        float line = at.h / 4.6F;
        float x = at.x + 0.12F;
        float wide = at.w - 0.24F;
        String name;
        String head;
        String foot;
        int lamp;
        if (router.isGenerating()) {
            head = "TEST";
            name = TestPatternGenerator.patternName(router.getPattern());
            foot = router.getPatternWidth() + "x" + router.getPatternHeight() + " " + router.getPatternFps();
            lamp = 0xFF40D8FF;
        } else if (router.getSourceName().isBlank()) {
            head = "IDLE";
            name = sources.isEmpty() ? "no sources" : "pick a key";
            foot = sources.size() + " on network";
            lamp = 0xFF707880;
        } else {
            int sdi = router.sdiOnAir();
            head = sdi > 0 ? "SDI " + sdi : selected >= 0 ? "IN " + (selected + 1) : "IN -";
            name = brief(router.getSourceName());
            foot = selected >= 0 ? "ON AIR" : "WAITING";
            lamp = selected >= 0 ? 0xFF46E070 : 0xFFFFB030;
        }
        screen.text(head, x, at.y + line * 0.5F, line * 1.1F, wide, 0xFF6FE8FF);
        screen.text(name, x, at.y + line * 2.1F, line * 0.75F, wide, 0xFFE8EEF2);
        screen.text(foot, x, at.y + line * 3.4F, line * 0.6F, wide, lamp);
        screen.box(at.x + at.w - 0.12F - line * 0.6F, at.y + line * 0.5F, line * 0.6F, line * 0.6F, lamp);

        Face.Pen keys = at.keys.pen(pose, buffers);
        for (int k = 0; k < KEYS; k++) {
            float cx = at.keyX + k % at.perRow * at.stepX;
            float cy = at.keyY + k / at.perRow * at.stepY;
            if (k == selected) {
                keys.box(cx - at.half, cy - at.half, at.half * 2, at.half * 2, 0xFF34D45E);
            } else if (k >= sources.size()) {
                keys.box(cx - at.half, cy - at.half, at.half * 2, at.half * 2, 0xB0101418);
            }
        }
        keys.raise();
        if (selected >= 0 && selected < KEYS) {
            keys.centred(String.valueOf(selected + 1), at.keyX + selected % at.perRow * at.stepX,
                    at.keyY + selected / at.perRow * at.stepY - at.half * 0.6F, at.half * 1.2F, 1, 0xFF06120A);
        }
    }

    /** The key under these coordinates of the key face, or -1. */
    public static int keyAt(Layout at, float[] aim) {
        for (int k = 0; aim != null && k < KEYS; k++) {
            if (Math.abs(aim[0] - at.keyX - k % at.perRow * at.stepX) <= at.half * 1.15F
                    && Math.abs(aim[1] - at.keyY - k / at.perRow * at.stepY) <= at.half * 1.15F) {
                return k;
            }
        }
        return -1;
    }

    /** What pressing key {@code k} does; {@code apply} gets the source to route. */
    public static Component press(NdiRouterBlockEntity router, int k, java.util.function.Consumer<String> apply) {
        List<String> sources = sources(router);
        if (k >= sources.size()) {
            return Component.translatable("gui.ndidisplays.router.key_empty", k + 1);
        }
        apply.accept(sources.get(k));
        return Component.translatable("gui.ndidisplays.router.key", k + 1, sources.get(k));
    }
}
