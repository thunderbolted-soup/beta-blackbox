package blackbox.mod.mixin;

import blackbox.mod.Interactions;
import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import net.minecraft.entity.Entity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.entity.projectile.FishingBobberEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;

@Mixin(FishingBobberEntity.class)
abstract class FishingBobberEntityMixin {
    @Shadow private int hookCountdown;
    @Shadow public Entity hookedEntity;
    @Shadow public PlayerEntity owner;

    @WrapMethod(method = "tick")
    private void blackbox$wait(Operation<Void> original) {
        Entity self = (Entity) (Object) this;
        int before = this.hookCountdown;
        boolean gone = self.dead;
        original.call();
        if (self.dead && !gone) Interactions.lineLost(self, this.owner);
        else if (before == 0 && this.hookCountdown > 0) Interactions.bite(self, this.hookCountdown);
        else if (before > 0 && this.hookCountdown == 0) Interactions.missed(self);
    }

    @WrapMethod(method = "use")
    private int blackbox$reel(Operation<Integer> original) {
        Entity hooked = this.hookedEntity;
        int code = original.call();
        Interactions.reeled(this.owner, code, hooked);
        return code;
    }
}
