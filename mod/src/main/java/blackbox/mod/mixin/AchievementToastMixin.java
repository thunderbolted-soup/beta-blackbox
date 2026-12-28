package blackbox.mod.mixin;

import blackbox.mod.Statistics;
import net.minecraft.achievement.Achievement;
import net.minecraft.client.gui.hud.toast.AchievementToast;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(AchievementToast.class)
abstract class AchievementToastMixin {
    @Inject(method = "set", at = @At("RETURN"))
    private void blackbox$got(Achievement achievement, CallbackInfo ci) {
        Statistics.toast(achievement, false);
    }

    @Inject(method = "setTutorial", at = @At("RETURN"))
    private void blackbox$hint(Achievement achievement, CallbackInfo ci) {
        Statistics.toast(achievement, true);
    }
}
