package blackbox.mod.viewer.mixin;

import blackbox.mod.viewer.Viewer;
import net.minecraft.client.render.GameRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Splashes and the sound of the rain: they would go on, and pile up, while the recording stands still. */
@Mixin(GameRenderer.class)
abstract class RainViewMixin {
    @Inject(method = "renderRain", at = @At("HEAD"), cancellable = true)
    private void blackbox$noSplashes(CallbackInfo ci) {
        if (Viewer.on()) ci.cancel();
    }
}
