package blackbox.mod.mixin;

import blackbox.mod.Mobs;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.entity.Entity;
import net.minecraft.entity.mob.SpiderEntity;
import org.objectweb.asm.Opcodes;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(SpiderEntity.class)
abstract class SpiderEntityMixin {
    /** In the light it loses interest. */
    @WrapOperation(method = "attack", at = @At(value = "FIELD", opcode = Opcodes.PUTFIELD,
            target = "Lnet/minecraft/entity/mob/SpiderEntity;target:Lnet/minecraft/entity/Entity;"))
    private void blackbox$light(SpiderEntity self, Entity target, Operation<Void> original) {
        original.call(self, target);
        Mobs.target(self, target, "light");
    }

    @Inject(method = "attack", at = @At(value = "FIELD", opcode = Opcodes.PUTFIELD, shift = At.Shift.AFTER,
            target = "Lnet/minecraft/entity/mob/SpiderEntity;velocityY:D"))
    private void blackbox$leap(Entity other, float distance, CallbackInfo ci) {
        Mobs.leaped((SpiderEntity) (Object) this);
    }
}
