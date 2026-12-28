package testkit.mixin;

import net.minecraft.client.gui.screen.Screen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import testkit.InputScenarios;

/** A clipboard of our own: the user's is neither read nor changed. After the recorder's hook. */
@Mixin(value = Screen.class, priority = 1500)
abstract class ClipboardMixin {
    @Inject(method = "getClipboard", at = @At("HEAD"), cancellable = true)
    private static void testkit$clipboard(CallbackInfoReturnable<String> cir) {
        if (InputScenarios.clipboard != null) cir.setReturnValue(InputScenarios.clipboard);
    }
}
