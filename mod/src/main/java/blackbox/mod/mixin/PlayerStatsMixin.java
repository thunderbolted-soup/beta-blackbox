package blackbox.mod.mixin;

import blackbox.mod.Statistics;
import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import net.minecraft.stat.PlayerStats;
import net.minecraft.stat.Stat;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.Map;

@Mixin(PlayerStats.class)
abstract class PlayerStatsMixin {
    @Inject(method = "increment(Lnet/minecraft/stat/Stat;I)V", at = @At("RETURN"))
    private void blackbox$grew(Stat stat, int amount, CallbackInfo ci) {
        Statistics.grew((PlayerStats) (Object) this, stat, amount);
    }

    @WrapMethod(method = "tick(Ljava/util/Map;)V")
    private void blackbox$replaced(Map stats, Operation<Void> original) {
        Statistics.replaced((PlayerStats) (Object) this, () -> original.call(stats));
    }

    @Inject(method = "deserialize", at = @At("RETURN"))
    private static void blackbox$understood(String data, CallbackInfoReturnable<Map> cir) {
        Statistics.understood(data, cir.getReturnValue());
    }
}
