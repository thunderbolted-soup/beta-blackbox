package blackbox.mod.mixin;

import blackbox.mod.Blackbox;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.hud.InGameHud;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(InGameHud.class)
abstract class InGameHudMixin {
    @Shadow private Minecraft minecraft;

    @Inject(method = "render", at = @At("RETURN"))
    private void blackbox$message(float tickDelta, boolean screenOpen, int mouseX, int mouseY, CallbackInfo ci) {
        Blackbox.drawMessage(this.minecraft);
    }
}
