package blackbox.mod.mixin;

import blackbox.mod.Mobs;
import blackbox.mod.States;
import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import net.minecraft.entity.Entity;
import net.minecraft.entity.mob.PigZombieEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;

@Mixin(PigZombieEntity.class)
abstract class PigZombieEntityMixin {
    @Shadow private int anger;

    @WrapMethod(method = "makeAngry")
    private void blackbox$angry(Entity target, Operation<Void> original) {
        int before = this.anger;
        original.call(target);
        PigZombieEntity self = (PigZombieEntity) (Object) this;
        if (before == 0) States.became(self, "angry", "at", target, "anger", this.anger);
        Mobs.target(self, target, "angry");
    }
}
