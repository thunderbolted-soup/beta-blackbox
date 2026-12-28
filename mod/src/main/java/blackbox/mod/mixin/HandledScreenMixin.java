package blackbox.mod.mixin;

import blackbox.mod.Inventories;
import net.minecraft.client.gui.screen.ingame.HandledScreen;
import net.minecraft.screen.ScreenHandler;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(HandledScreen.class)
abstract class HandledScreenMixin {
    @Shadow public ScreenHandler handler;

    @Inject(method = "init", at = @At("RETURN"))
    private void blackbox$opened(CallbackInfo ci) {
        Inventories.screen(this.handler);
    }
}
