package testkit.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import testkit.ViewerScenarios;

/** The clipboard of the user is not ours. */
@Pseudo
@Mixin(targets = "blackbox.mod.viewer.Panel", remap = false)
abstract class ViewerClipboard {
    @Inject(method = "copy(Ljava/lang/String;)V", at = @At("HEAD"), cancellable = true, remap = false)
    private static void testkit$copy(String text, CallbackInfo ci) {
        ViewerScenarios.copied = text;
        ci.cancel();
    }
}
