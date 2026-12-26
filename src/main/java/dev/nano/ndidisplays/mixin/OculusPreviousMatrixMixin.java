package dev.nano.ndidisplays.mixin;

import dev.nano.ndidisplays.compat.ShaderMotion;
import org.joml.Matrix4f;
import org.joml.Matrix4fc;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.function.Supplier;

/** Last frame's view and projection, see {@link ShaderMotion}. */
@Pseudo
@Mixin(targets = "net.irisshaders.iris.uniforms.MatrixUniforms$Previous", remap = false)
abstract class OculusPreviousMatrixMixin {

    @Shadow
    @Final
    private Supplier<Matrix4f> parent;

    @Inject(method = "get()Lorg/joml/Matrix4f;", at = @At("HEAD"), cancellable = true, remap = false)
    private void ndidisplays$standStill(CallbackInfoReturnable<Matrix4f> cir) {
        if (ShaderMotion.filming()) {
            cir.setReturnValue(new Matrix4f((Matrix4fc) parent.get()));
        }
    }
}
