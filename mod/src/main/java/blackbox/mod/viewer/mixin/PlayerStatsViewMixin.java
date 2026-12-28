package blackbox.mod.viewer.mixin;

import blackbox.mod.viewer.Viewer;
import net.minecraft.stat.PlayerStats;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Watching is not playing: nothing is counted and nothing is written. */
@Mixin(PlayerStats.class)
abstract class PlayerStatsViewMixin {
    @Inject(method = {"save", "tick()V", "increment(Lnet/minecraft/stat/Stat;I)V"}, at = @At("HEAD"), cancellable = true)
    private void blackbox$watching(CallbackInfo ci) {
        if (Viewer.on()) ci.cancel();
    }
}
