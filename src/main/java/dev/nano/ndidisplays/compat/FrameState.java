package dev.nano.ndidisplays.compat;

import com.mojang.logging.LogUtils;
import it.unimi.dsi.fastutil.floats.FloatUnaryOperator;
import net.minecraftforge.fml.ModList;
import org.slf4j.Logger;

import java.lang.reflect.Constructor;
import java.lang.reflect.Method;

/**
 * Per-frame state other mods keep for the player's view, set aside while a camera films.
 *
 * A capture is a second world render inside one frame. Stage Tents draws each run of cloth once
 * per frame, so a capture used up the player's turn and the cloth blinked out of their view.
 * OK Zoomer scales the field of view after Forge's event, so it zoomed the camera's lens too.
 *
 * Reflective, because neither mod is required; whatever fails is logged once and left alone.
 */
public final class FrameState {

    private static final Logger LOGGER = LogUtils.getLogger();

    private static boolean resolved;
    private static Method drapesNewFrame;
    private static Method zoomGet;
    private static Method zoomSet;
    private static Object zoomIdle;

    private FrameState() {
    }

    /** Call before a capture. Hand the result to {@link #playerTurn}. */
    public static Object cameraTurn() {
        resolve();
        newDrapeFrame();
        if (zoomSet == null) {
            return null;
        }
        try {
            // Only the transition is swapped. The zooming flag also decides when Embeddium culls
            // again, so flipping that would cost a full re-cull for every capture.
            Object player = zoomGet.invoke(null);
            zoomSet.invoke(null, zoomIdle);
            return player;
        } catch (ReflectiveOperationException | RuntimeException e) {
            LOGGER.warn("[ndidisplays] cannot keep OK Zoomer out of camera pictures", e);
            zoomSet = null;
            return null;
        }
    }

    /** Call after a capture, whether it worked or not. */
    public static void playerTurn(Object saved) {
        newDrapeFrame();
        if (saved == null || zoomSet == null) {
            return;
        }
        try {
            zoomSet.invoke(null, saved);
        } catch (ReflectiveOperationException | RuntimeException e) {
            LOGGER.warn("[ndidisplays] cannot give OK Zoomer its zoom back", e);
            zoomSet = null;
        }
    }

    private static void newDrapeFrame() {
        if (drapesNewFrame == null) {
            return;
        }
        try {
            drapesNewFrame.invoke(null);
        } catch (ReflectiveOperationException | RuntimeException e) {
            LOGGER.warn("[ndidisplays] Stage Tents' cloth may flicker while cameras film", e);
            drapesNewFrame = null;
        }
    }

    private static void resolve() {
        if (resolved) {
            return;
        }
        resolved = true;
        if (ModList.get().isLoaded("stagetents")) {
            try {
                Method method = Class.forName("com.nailec.stagetents.client.DrapeRenderer")
                        .getDeclaredMethod("beginFrame");
                method.setAccessible(true);
                drapesNewFrame = method;
            } catch (ReflectiveOperationException | LinkageError | RuntimeException e) {
                // Versions without this method draw every cloth on every pass: nothing to do.
                LOGGER.debug("[ndidisplays] this Stage Tents keeps no per-frame cloth list", e);
            }
        }
        if (ModList.get().isLoaded("ok_zoomer")) {
            try {
                Class<?> zoom = Class.forName("page.langeweile.ok_zoomer.zoom.Zoom");
                Class<?> mode = Class.forName(
                        "page.langeweile.ok_zoomer.zoom.transitions.EasedTransitionMode");
                FloatUnaryOperator still = x -> 1.0F;
                Constructor<?> idle = mode.getConstructor(FloatUnaryOperator.class, FloatUnaryOperator.class,
                        FloatUnaryOperator.class, int.class, int.class, int.class, boolean.class, boolean.class);
                zoomIdle = idle.newInstance(still, still, still, 0, 0, 0, false, false);
                zoomGet = zoom.getMethod("getTransitionMode");
                zoomSet = zoom.getMethod("setTransitionMode", mode);
            } catch (ReflectiveOperationException | LinkageError | RuntimeException e) {
                LOGGER.warn("[ndidisplays] this OK Zoomer is unknown; zooming will zoom cameras too", e);
                zoomSet = null;
            }
        }
    }
}
