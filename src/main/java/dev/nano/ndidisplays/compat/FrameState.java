package dev.nano.ndidisplays.compat;

import com.mojang.logging.LogUtils;
import it.unimi.dsi.fastutil.floats.FloatUnaryOperator;
import net.minecraft.Util;
import net.minecraftforge.fml.ModList;
import org.slf4j.Logger;

import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.OptionalLong;

/**
 * Per-frame state other mods keep for the player's view, set aside while a camera films.
 *
 * A capture is a second world render inside one frame. Stage Tents draws each run of cloth once
 * per frame, so a capture used up the player's turn and the cloth blinked out of their view.
 * OK Zoomer scales the field of view after Forge's event, so it zoomed the camera's lens too.
 * Oculus counts the time between world renders for the shader pack: a capture would eat part of the
 * player's frame time, and a pack that smooths its exposure with a bad one can go black for good.
 *
 * Reflective, because none of these mods is required; whatever fails is logged once and left alone.
 */
public final class FrameState {

    private static final Logger LOGGER = LogUtils.getLogger();

    private static boolean resolved;
    private static Method drapesNewFrame;
    private static Method zoomGet;
    private static Method zoomSet;
    private static Object zoomIdle;
    /** How long a capture's own frame lasted, as far as the shader pack is told. */
    private static final long CAPTURE_FRAME_NANOS = 16_000_000L;
    private static Object shaderClock;
    private static Field clockStart;
    private static Field clockStep;
    private static Field clockTotal;

    /** What the player's view had; a part is null when there was nothing to set aside. */
    private record Saved(Object zoom, Clock clock) {
    }

    private record Clock(Object start, float step, float total) {
    }

    private FrameState() {
    }

    /** Call before a capture. Hand the result to {@link #playerTurn}. */
    public static Object cameraTurn() {
        resolve();
        newDrapeFrame();
        return new Saved(stillZoom(), captureClock());
    }

    /** Call after a capture, whether it worked or not. */
    public static void playerTurn(Object state) {
        newDrapeFrame();
        if (!(state instanceof Saved saved)) {
            return;
        }
        if (saved.zoom() != null && zoomSet != null) {
            try {
                zoomSet.invoke(null, saved.zoom());
            } catch (ReflectiveOperationException | RuntimeException e) {
                LOGGER.warn("[ndidisplays] cannot give OK Zoomer its zoom back", e);
                zoomSet = null;
            }
        }
        if (saved.clock() != null && shaderClock != null) {
            try {
                clockStart.set(shaderClock, saved.clock().start());
                clockStep.setFloat(shaderClock, saved.clock().step());
                clockTotal.setFloat(shaderClock, saved.clock().total());
            } catch (ReflectiveOperationException | RuntimeException e) {
                LOGGER.warn("[ndidisplays] cannot give the shader pack its clock back", e);
                shaderClock = null;
            }
        }
    }

    private static Object stillZoom() {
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

    private static Clock captureClock() {
        if (shaderClock == null) {
            return null;
        }
        try {
            Clock player = new Clock(clockStart.get(shaderClock), clockStep.getFloat(shaderClock),
                    clockTotal.getFloat(shaderClock));
            clockStart.set(shaderClock, OptionalLong.of(Util.getNanos() - CAPTURE_FRAME_NANOS));
            return player;
        } catch (ReflectiveOperationException | RuntimeException e) {
            LOGGER.warn("[ndidisplays] the shader pack counts camera captures as frames of its own", e);
            shaderClock = null;
            return null;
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
        if (ModList.get().isLoaded("oculus")) {
            try {
                Object timer = Class.forName("net.irisshaders.iris.uniforms.SystemTimeUniforms")
                        .getField("TIMER").get(null);
                clockStart = privateField(timer, "lastStartTime");
                clockStep = privateField(timer, "lastFrameTime");
                clockTotal = privateField(timer, "frameTimeCounter");
                shaderClock = timer;
            } catch (ReflectiveOperationException | LinkageError | RuntimeException e) {
                LOGGER.warn("[ndidisplays] this Oculus is unknown; its shader clock counts captures too", e);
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

    private static Field privateField(Object owner, String name) throws NoSuchFieldException {
        Field field = owner.getClass().getDeclaredField(name);
        field.setAccessible(true);
        return field;
    }
}
