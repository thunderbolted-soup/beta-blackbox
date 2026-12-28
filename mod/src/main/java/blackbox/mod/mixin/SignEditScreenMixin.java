package blackbox.mod.mixin;

import blackbox.mod.Interactions;
import net.minecraft.block.entity.SignBlockEntity;
import net.minecraft.client.gui.screen.ingame.SignEditScreen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(SignEditScreen.class)
abstract class SignEditScreenMixin {
    @Shadow private SignBlockEntity sign;

    @Inject(method = "removed", at = @At("HEAD"))
    private void blackbox$written(CallbackInfo ci) {
        Interactions.sign(this.sign);
    }
}
