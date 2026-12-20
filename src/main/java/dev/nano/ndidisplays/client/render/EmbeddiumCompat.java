package dev.nano.ndidisplays.client.render;

import net.minecraft.world.phys.Vec3;

import java.lang.reflect.Field;
import java.lang.reflect.Method;

/**
 * Stops Embeddium/Sodium from re-running its occlusion search for camera captures.
 *
 * Sodium's world renderer compares the camera position/rotation against its last-seen
 * values and re-runs a full synchronous section BFS when they differ. A capture moves
 * the camera to the rig and back every frame, so without this every captured frame
 * costs an extra re-cull. Pinning the last-seen values to the rig makes the capture
 * reuse the player's existing render list, drawn from the rig's viewpoint.
 *
 * That reuse is exactly the visibility bug for the off-screen pass: Sodium's list is a
 * section set reached from the PLAYER, and frustum-culling it from the rig still leaves
 * every section the player's own camera never reached missing — a camera pointed at the
 * stage from a booth, or at the back of a wall, put the sky on air. The vanilla renderer
 * got a camera-built set instead (see CameraFeedManager#cameraChunkStorage); Sodium keeps
 * its own culling, so the correct answer there is to let it run for the rig as well.
 *
 * Reuse is therefore off by default and costs one extra section update per captured
 * frame where the rig is not where the player is. Put it back — trading a correct
 * second viewpoint for frame time — with {@code -Dndidisplays.embeddiumReuse=true}.
 *
 * All reflection; Embeddium is a soft dependency.
 */
public final class EmbeddiumCompat {

    /**
     * Opt-in: reuse the player's Sodium section list for captures. Off by default because
     * that list was culled for the player's camera, not the rig's.
     */
    private static final boolean REUSE_PLAYER_LIST =
            Boolean.getBoolean("ndidisplays.embeddiumReuse");

    private static boolean probed;
    private static Method instanceNullable;
    private static Field lastCameraX;
    private static Field lastCameraY;
    private static Field lastCameraZ;
    private static Field lastCameraPitch;
    private static Field lastCameraYaw;

    private static Object renderer;
    private static double savedX;
    private static double savedY;
    private static double savedZ;
    private static double savedPitch;
    private static double savedYaw;
    private static boolean pinned;

    private EmbeddiumCompat() {
    }

    private static void probe() {
        probed = true;
        try {
            Class<?> swr = Class.forName("me.jellysquid.mods.sodium.client.render.SodiumWorldRenderer");
            instanceNullable = swr.getMethod("instanceNullable");
            lastCameraX = swr.getDeclaredField("lastCameraX");
            lastCameraY = swr.getDeclaredField("lastCameraY");
            lastCameraZ = swr.getDeclaredField("lastCameraZ");
            lastCameraPitch = swr.getDeclaredField("lastCameraPitch");
            lastCameraYaw = swr.getDeclaredField("lastCameraYaw");
            lastCameraX.setAccessible(true);
            lastCameraY.setAccessible(true);
            lastCameraZ.setAccessible(true);
            lastCameraPitch.setAccessible(true);
            lastCameraYaw.setAccessible(true);
        } catch (Throwable t) {
            instanceNullable = null; // Embeddium absent or incompatible: no-op
        }
    }

    /** Call before a capture render; pass the rig camera's eye and angles. */
    public static void pinCamera(Vec3 eye, float pitch, float yaw) {
        if (!REUSE_PLAYER_LIST) {
            // Let Sodium cull for the rig camera. Its list is built for whatever camera asked
            // last, so pinning it to the rig would hand the capture the player's sections.
            pinned = false;
            return;
        }
        if (!probed) {
            probe();
        }
        if (instanceNullable == null) {
            return;
        }
        try {
            renderer = instanceNullable.invoke(null);
            if (renderer == null) {
                return;
            }
            savedX = lastCameraX.getDouble(renderer);
            savedY = lastCameraY.getDouble(renderer);
            savedZ = lastCameraZ.getDouble(renderer);
            savedPitch = lastCameraPitch.getDouble(renderer);
            savedYaw = lastCameraYaw.getDouble(renderer);
            lastCameraX.setDouble(renderer, eye.x);
            lastCameraY.setDouble(renderer, eye.y);
            lastCameraZ.setDouble(renderer, eye.z);
            lastCameraPitch.setDouble(renderer, pitch);
            lastCameraYaw.setDouble(renderer, yaw);
            pinned = true;
        } catch (Throwable t) {
            pinned = false;
        }
    }

    /** Call after the capture render, mirroring {@link #pinCamera}. */
    public static void restoreCamera() {
        if (!pinned || renderer == null) {
            return;
        }
        pinned = false;
        try {
            lastCameraX.setDouble(renderer, savedX);
            lastCameraY.setDouble(renderer, savedY);
            lastCameraZ.setDouble(renderer, savedZ);
            lastCameraPitch.setDouble(renderer, savedPitch);
            lastCameraYaw.setDouble(renderer, savedYaw);
        } catch (Throwable ignored) {
        } finally {
            renderer = null;
        }
    }
}
