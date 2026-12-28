package blackbox.mod.viewer.mixin;

import blackbox.mod.viewer.Viewer;
import net.minecraft.client.render.GameRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(GameRenderer.class)
abstract class HandViewMixin {
    @Inject(method = "renderFirstPersonHand", at = @At("HEAD"), cancellable = true)
    private void blackbox$noHand(CallbackInfo ci) {
        if (!Viewer.hand()) ci.cancel();
    }
}
