package blackbox.mod.mixin;

import blackbox.mod.Mobs;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.entity.Entity;
import net.minecraft.entity.mob.MonsterEntity;
import org.objectweb.asm.Opcodes;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(MonsterEntity.class)
abstract class MonsterEntityMixin {
    @WrapOperation(method = "damage", at = @At(value = "FIELD", opcode = Opcodes.PUTFIELD,
            target = "Lnet/minecraft/entity/mob/MonsterEntity;target:Lnet/minecraft/entity/Entity;"))
    private void blackbox$revenge(MonsterEntity self, Entity target, Operation<Void> original) {
        original.call(self, target);
        Mobs.target(self, target, target == null ? "hurt_by_nobody" : "hurt_by");
    }
}
