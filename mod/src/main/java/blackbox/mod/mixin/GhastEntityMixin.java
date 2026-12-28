package blackbox.mod.mixin;

import blackbox.mod.Mobs;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.entity.Entity;
import net.minecraft.entity.mob.GhastEntity;
import org.objectweb.asm.Opcodes;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;

/** It is not a MobEntity and has a target of its own: the nearest player within 100 blocks, seen or not. */
@Mixin(GhastEntity.class)
abstract class GhastEntityMixin {
    @Shadow private Entity target;

    @WrapOperation(method = "tickLiving", at = @At(value = "FIELD", opcode = Opcodes.PUTFIELD,
            target = "Lnet/minecraft/entity/mob/GhastEntity;target:Lnet/minecraft/entity/Entity;"))
    private void blackbox$target(GhastEntity self, Entity target, Operation<Void> original) {
        String why = target != null ? "near" : this.target != null && this.target.dead ? "dead" : "too_far";
        original.call(self, target);
        Mobs.target(self, target, why);
    }
}
