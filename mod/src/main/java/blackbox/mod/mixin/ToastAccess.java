package blackbox.mod.mixin;

import net.minecraft.client.gui.hud.toast.AchievementToast;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(AchievementToast.class)
public interface ToastAccess {
    @Accessor("startTime") long blackbox$startTime();
}
