package blackbox.mod.mixin;

import blackbox.mod.Causes;
import blackbox.mod.Damage;
import blackbox.mod.Movement;
import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.entity.Entity;
import net.minecraft.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(LivingEntity.class)
abstract class LivingEntityMixin {
    @Shadow public int health;

    @WrapMethod(method = "damage")
    private boolean blackbox$damage(Entity by, int amount, Operation<Boolean> original) {
        Damage.Hit hit = Damage.begin((LivingEntity) (Object) this, by, amount);
        boolean accepted = false;
        try {
            return accepted = original.call(by, amount);
        } finally {
            Damage.end(hit, accepted);
        }
    }

    @WrapMethod(method = "onLanding")
    private void blackbox$landing(float distance, Operation<Void> original) {
        int mark = Movement.landing((LivingEntity) (Object) this, distance);
        try {
            original.call(distance);
        } finally {
            Causes.leave(mark);
        }
    }

    @WrapOperation(method = "onLanding", at = @At(value = "INVOKE", target = "Lnet/minecraft/entity/LivingEntity;damage(Lnet/minecraft/entity/Entity;I)Z"))
    private boolean blackbox$fall(LivingEntity self, Entity by, int amount, Operation<Boolean> original) {
        Damage.cause("fall");
        try {
            return original.call(self, by, amount);
        } finally {
            Damage.cause(null);
        }
    }

    @WrapOperation(method = "baseTick", at = @At(value = "INVOKE", target = "Lnet/minecraft/entity/LivingEntity;damage(Lnet/minecraft/entity/Entity;I)Z", ordinal = 0))
    private boolean blackbox$suffocation(LivingEntity self, Entity by, int amount, Operation<Boolean> original) {
        Damage.cause("suffocation");
        try {
            return original.call(self, by, amount);
        } finally {
            Damage.cause(null);
        }
    }

    @WrapOperation(method = "baseTick", at = @At(value = "INVOKE", target = "Lnet/minecraft/entity/LivingEntity;damage(Lnet/minecraft/entity/Entity;I)Z", ordinal = 1))
    private boolean blackbox$drowning(LivingEntity self, Entity by, int amount, Operation<Boolean> original) {
        Damage.cause("drowning");
        try {
            return original.call(self, by, amount);
        } finally {
            Damage.cause(null);
        }
    }

    @WrapOperation(method = "tickInVoid", at = @At(value = "INVOKE", target = "Lnet/minecraft/entity/LivingEntity;damage(Lnet/minecraft/entity/Entity;I)Z"))
    private boolean blackbox$void(LivingEntity self, Entity by, int amount, Operation<Boolean> original) {
        Damage.cause("void");
        try {
            return original.call(self, by, amount);
        } finally {
            Damage.cause(null);
        }
    }

    @WrapMethod(method = "heal")
    private void blackbox$heal(int amount, Operation<Void> original) {
        int before = this.health;
        original.call(amount);
        Damage.healed((LivingEntity) (Object) this, amount, before);
    }

    @Inject(method = "jump", at = @At("RETURN"))
    private void blackbox$jump(CallbackInfo ci) {
        Movement.jumped((LivingEntity) (Object) this);
    }

    @Inject(method = "applyKnockback", at = @At("RETURN"))
    private void blackbox$knockback(Entity by, int amount, double dx, double dz, CallbackInfo ci) {
        Movement.knockedBack((LivingEntity) (Object) this, by);
    }
}
