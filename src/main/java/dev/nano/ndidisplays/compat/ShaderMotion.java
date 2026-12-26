package dev.nano.ndidisplays.compat;

/**
 * Whether the shader pack is drawing for a camera. A pack compares each frame's camera with the
 * frame before to blur motion and to find old pixels again. A capture in between looked like the
 * player leaping to the camera and back: some packs smeared the whole screen at every picture.
 * The mixins on Oculus ask here, so a camera seems to stand still and the player's own last frame
 * stays the one the next is compared with.
 */
public final class ShaderMotion {

    private static boolean filming;

    private ShaderMotion() {
    }

    public static boolean filming() {
        return filming;
    }

    public static void setFilming(boolean now) {
        filming = now;
    }
}
