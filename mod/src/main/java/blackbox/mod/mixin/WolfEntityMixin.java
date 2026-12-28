package blackbox.mod.mixin;

import blackbox.mod.Mobs;
import blackbox.mod.States;
import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.entity.Entity;
import net.minecraft.entity.passive.WolfEntity;
import org.objectweb.asm.Opcodes;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(WolfEntity.class)
abstract class WolfEntityMixin {
    @Shadow public abstract boolean isInSittingPose();

    @Shadow public abstract boolean isAngry();

    @Shadow public abstract boolean isTamed();

    /** Its own target, or that of another wolf near it. */
    @WrapOperation(method = "damage(Lnet/minecraft/entity/Entity;I)Z", at = @At(value = "FIELD", opcode = Opcodes.PUTFIELD,
            target = "Lnet/minecraft/entity/passive/WolfEntity;target:Lnet/minecraft/entity/Entity;"))
    private void blackbox$revenge(WolfEntity wolf, Entity target, Operation<Void> original) {
        original.call(wolf, target);
        Mobs.target(wolf, target, (Object) wolf == this ? "hurt_by" : "pack");
    }

    @Inject(method = "attack", at = @At(value = "FIELD", opcode = Opcodes.PUTFIELD, shift = At.Shift.AFTER,
            target = "Lnet/minecraft/entity/passive/WolfEntity;velocityY:D"))
    private void blackbox$leap(Entity other, float distance, CallbackInfo ci) {
        Mobs.leaped((WolfEntity) (Object) this);
    }

    @WrapMethod(method = "setSitting")
    private void blackbox$sitting(boolean sitting, Operation<Void> original) {
        boolean before = this.isInSittingPose();
        original.call(sitting);
        if (before != this.isInSittingPose()) States.became((WolfEntity) (Object) this, before ? "stands" : "sits");
    }

    @WrapMethod(method = "setAngry")
    private void blackbox$angry(boolean angry, Operation<Void> original) {
        boolean before = this.isAngry();
        original.call(angry);
        if (before != this.isAngry()) States.became((WolfEntity) (Object) this, before ? "calm" : "angry");
    }

    @WrapMethod(method = "setTamed")
    private void blackbox$tamed(boolean tamed, Operation<Void> original) {
        boolean before = this.isTamed();
        original.call(tamed);
        if (before != this.isTamed()) States.became((WolfEntity) (Object) this, before ? "wild" : "tamed");
    }
}
