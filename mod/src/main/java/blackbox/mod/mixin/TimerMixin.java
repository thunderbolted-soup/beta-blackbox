package blackbox.mod.mixin;

import blackbox.mod.Blackbox;
import net.minecraft.client.util.Timer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Timer.class)
abstract class TimerMixin {
    @Shadow public int ticksThisFrame;
    @Shadow public float partialTick;

    @Inject(method = "advance", at = @At("RETURN"))
    private void blackbox$frame(CallbackInfo ci) {
        Blackbox.frame(this.ticksThisFrame, this.partialTick);
    }
}
