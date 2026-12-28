package blackbox.mod.mixin;

import blackbox.mod.States;
import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import net.minecraft.entity.LightningEntity;
import net.minecraft.entity.passive.PigEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;

@Mixin(PigEntity.class)
abstract class PigEntityMixin {
    @Shadow public abstract boolean isSaddled();

    @WrapMethod(method = "setSaddled")
    private void blackbox$saddled(boolean saddled, Operation<Void> original) {
        boolean before = this.isSaddled();
        original.call(saddled);
        if (before != this.isSaddled()) States.became((PigEntity) (Object) this, before ? "unsaddled" : "saddled");
    }

    @WrapMethod(method = "onStruckByLightning")
    private void blackbox$converted(LightningEntity lightning, Operation<Void> original) {
        Object open = States.makes((PigEntity) (Object) this, "converted");
        try {
            original.call(lightning);
        } finally {
            States.made(open);
        }
    }
}
