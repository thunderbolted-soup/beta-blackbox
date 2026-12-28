package blackbox.mod.mixin;

import blackbox.mod.Effects;
import net.minecraft.entity.player.PlayerEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(PlayerEntity.class)
abstract class SwingMixin {
    @Inject(method = "swingHand", at = @At("HEAD"))
    private void blackbox$swing(CallbackInfo ci) {
        Effects.swing((PlayerEntity) (Object) this);
    }
}
