package testkit.mixin;

import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import testkit.ViewerScenarios;

@Mixin(value = Minecraft.class, priority = 1400)
abstract class ViewerDriver {
    @Inject(method = "tick", at = @At("HEAD"))
    private void testkit$watch(CallbackInfo ci) {
        ViewerScenarios.step((Minecraft) (Object) this);
    }

    @Inject(method = "run", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/render/GameRenderer;onFrameUpdate(F)V"))
    private void testkit$frame(CallbackInfo ci) {
        ViewerScenarios.frame();
    }
}
