package blackbox.mod.mixin;

import blackbox.mod.Mobs;
import blackbox.mod.States;
import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import net.minecraft.entity.LightningEntity;
import net.minecraft.entity.mob.CreeperEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;

@Mixin(CreeperEntity.class)
abstract class CreeperEntityMixin {
    @Shadow private int getFuseSpeed() {
        throw new AssertionError();
    }

    @Shadow public abstract boolean isCharged();

    @WrapMethod(method = "setFuseSpeed")
    private void blackbox$fuse(int speed, Operation<Void> original) {
        int before = this.getFuseSpeed();
        original.call(speed);
        Mobs.fuse((CreeperEntity) (Object) this, before, speed);
    }

    @WrapMethod(method = "onStruckByLightning")
    private void blackbox$charged(LightningEntity lightning, Operation<Void> original) {
        boolean before = this.isCharged();
        original.call(lightning);
        if (!before && this.isCharged()) States.became((CreeperEntity) (Object) this, "charged", "by", lightning);
    }
}
