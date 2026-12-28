package blackbox.mod.mixin;

import blackbox.mod.Inputs;
import blackbox.mod.Screens;
import blackbox.mod.Window;
import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screen.Screen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** Where the game takes presses out of the queue while no screen is open, and what they lead to. */
@Mixin(Minecraft.class)
abstract class MinecraftInputMixin {
    @WrapOperation(method = "tick", at = @At(value = "INVOKE", target = "Lorg/lwjgl/input/Keyboard;next()Z", remap = false))
    private boolean blackbox$key(Operation<Boolean> original) {
        return Inputs.key(original.call());
    }

    @WrapOperation(method = "tick", at = @At(value = "INVOKE", target = "Lorg/lwjgl/input/Mouse;next()Z", remap = false))
    private boolean blackbox$mouse(Operation<Boolean> original) {
        return Inputs.mouse(original.call(), true);
    }

    @WrapOperation(method = "tick", at = @At(value = "INVOKE", target = "Lorg/lwjgl/input/Mouse;getEventDWheel()I", remap = false))
    private int blackbox$reached(Operation<Integer> original) {
        return Inputs.reached(original.call());
    }

    @WrapMethod(method = "setScreen")
    private void blackbox$screen(Screen screen, Operation<Void> original) {
        Screens.set(screen, () -> original.call(screen));
    }

    @WrapMethod(method = "lockMouse")
    private void blackbox$lock(Operation<Void> original) {
        Inputs.grab(original::call);
    }

    @WrapMethod(method = "unlockMouse")
    private void blackbox$unlock(Operation<Void> original) {
        Inputs.grab(original::call);
    }

    // gambac replaces the method itself, so it is met where it is called
    @WrapOperation(method = "tick", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/Minecraft;toggleFullscreen()V"))
    private void blackbox$fullscreen(Minecraft self, Operation<Void> original) {
        Window.toggle(false, () -> original.call(self));
    }

    @WrapOperation(method = "run", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/Minecraft;toggleFullscreen()V"))
    private void blackbox$leaveFullscreen(Minecraft self, Operation<Void> original) {
        Window.toggle(true, () -> original.call(self));
    }
}
