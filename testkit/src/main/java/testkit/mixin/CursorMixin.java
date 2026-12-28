package testkit.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Mouse;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import testkit.InputScenarios;

/** While presses are fed the game believes that it has focus, and the user's cursor stays where it is. */
@Mixin(Minecraft.class)
abstract class CursorMixin {
    @WrapOperation(method = "lockMouse", at = @At(value = "INVOKE", target = "Lorg/lwjgl/opengl/Display;isActive()Z", remap = false))
    private boolean testkit$focused(Operation<Boolean> original) {
        return InputScenarios.FED || original.call();
    }

    @WrapOperation(method = "lockMouse", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/Mouse;lockCursor()V"))
    private void testkit$lock(Mouse mouse, Operation<Void> original) {
        if (!InputScenarios.FED) original.call(mouse);
    }

    @WrapOperation(method = "unlockMouse", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/Mouse;unlockCursor()V"))
    private void testkit$unlock(Mouse mouse, Operation<Void> original) {
        if (!InputScenarios.FED) original.call(mouse);
    }
}
