package blackbox.mod.viewer.mixin;

import blackbox.mod.viewer.Viewer;
import net.minecraft.client.gui.hud.InGameHud;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Hearts and the hotbar are those of somebody who plays. */
@Mixin(value = InGameHud.class, priority = 500)
abstract class InGameHudViewMixin {
    @Inject(method = "render", at = @At("HEAD"), cancellable = true)
    private void blackbox$watching(CallbackInfo ci) {
        if (Viewer.on()) ci.cancel();
    }
}
