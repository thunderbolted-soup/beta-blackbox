package blackbox.mod.mixin;

import blackbox.mod.Blackbox;
import net.minecraft.client.Minecraft;
import net.minecraft.client.render.GameRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(GameRenderer.class)
abstract class GameRendererMixin {
    @Shadow private Minecraft client;

    @Inject(method = "onFrameUpdate", at = @At("RETURN"))
    private void blackbox$frameDone(float tickDelta, CallbackInfo ci) {
        Blackbox.afterFrame(this.client);
    }
}
