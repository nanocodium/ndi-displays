package dev.nano.ndidisplays.mixin;

import dev.nano.ndidisplays.compat.ShaderMotion;
import net.minecraft.client.Minecraft;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3d;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** This and last frame's camera position, see {@link ShaderMotion}. */
@Pseudo
@Mixin(targets = "net.irisshaders.iris.uniforms.CameraUniforms$CameraPositionTracker", remap = false)
abstract class OculusCameraTrackerMixin {

    @Shadow
    @Final
    private Vector3d shift;
    @Shadow
    private Vector3d previousCameraPosition;
    @Shadow
    private Vector3d currentCameraPosition;
    @Shadow
    private Vector3d previousCameraPositionUnshifted;
    @Shadow
    private Vector3d currentCameraPositionUnshifted;

    /** The player's two positions, while cameras film: the shifted and the plain one. */
    @Unique
    private Vector3d ndidisplays$player;
    @Unique
    private Vector3d ndidisplays$playerUnshifted;

    @Inject(method = "update()V", at = @At("HEAD"), cancellable = true, remap = false)
    private void ndidisplays$standStill(CallbackInfo ci) {
        if (ShaderMotion.filming()) {
            if (ndidisplays$player == null) {
                ndidisplays$player = currentCameraPosition;
                ndidisplays$playerUnshifted = currentCameraPositionUnshifted;
            }
            Vec3 eye = Minecraft.getInstance().gameRenderer.getMainCamera().getPosition();
            currentCameraPositionUnshifted = new Vector3d(eye.x, eye.y, eye.z);
            previousCameraPositionUnshifted = new Vector3d(currentCameraPositionUnshifted);
            currentCameraPosition = new Vector3d(currentCameraPositionUnshifted).add(shift);
            previousCameraPosition = new Vector3d(currentCameraPosition);
            ci.cancel();
        } else if (ndidisplays$player != null) {
            // Moved on to "previous" by the update that follows.
            currentCameraPosition = ndidisplays$player;
            currentCameraPositionUnshifted = ndidisplays$playerUnshifted;
            ndidisplays$player = null;
            ndidisplays$playerUnshifted = null;
        }
    }
}
