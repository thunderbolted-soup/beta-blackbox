package testkit.mixin;

import net.minecraft.client.render.GameRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import testkit.ViewerScenarios;

/** Between which ticks a frame was drawn: a picture is compared with the same place. */
@Mixin(GameRenderer.class)
abstract class FramePart {
    @Inject(method = "onFrameUpdate", at = @At("HEAD"))
    private void testkit$part(float partial, CallbackInfo ci) {
        ViewerScenarios.partial = partial;
    }
}
