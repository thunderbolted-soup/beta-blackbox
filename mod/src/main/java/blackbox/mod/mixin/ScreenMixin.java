package blackbox.mod.mixin;

import blackbox.mod.Inputs;
import blackbox.mod.Screens;
import blackbox.mod.Window;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screen.Screen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Where the game takes presses out of the queue while a screen is open. */
@Mixin(Screen.class)
abstract class ScreenMixin {
    @WrapOperation(method = "tickInput", at = @At(value = "INVOKE", target = "Lorg/lwjgl/input/Keyboard;next()Z", remap = false))
    private boolean blackbox$key(Operation<Boolean> original) {
        return Inputs.key(original.call());
    }

    @WrapOperation(method = "tickInput", at = @At(value = "INVOKE", target = "Lorg/lwjgl/input/Mouse;next()Z", remap = false))
    private boolean blackbox$mouse(Operation<Boolean> original) {
        return Inputs.mouse(original.call(), false);
    }

    @WrapOperation(method = "onKeyboardEvent", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/Minecraft;toggleFullscreen()V"))
    private void blackbox$fullscreen(Minecraft minecraft, Operation<Void> original) {
        Window.toggle(false, () -> original.call(minecraft));
    }

    @Inject(method = "getClipboard", at = @At("HEAD"))
    private static void blackbox$pasted(CallbackInfoReturnable<String> cir) {
        Screens.pasted();
    }
}
