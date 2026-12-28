package blackbox.mod.mixin;

import blackbox.mod.Blackbox;
import blackbox.mod.Born;
import blackbox.mod.Collisions;
import blackbox.mod.Damage;
import blackbox.mod.Movement;
import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.List;

@Mixin(Entity.class)
abstract class EntityMixin implements Born {
    @Unique private long blackbox$born;

    @Inject(method = "move", at = @At("HEAD"))
    private void blackbox$asked(double dx, double dy, double dz, CallbackInfo ci) {
        Blackbox.moveAsked((Entity) (Object) this, dx, dy, dz);
        Movement.asked((Entity) (Object) this, dx, dy, dz);
        Collisions.begin((Entity) (Object) this, dx, dy, dz);
    }

    @Inject(method = "move", at = @At("RETURN"))
    private void blackbox$moved(double dx, double dy, double dz, CallbackInfo ci) {
        Collisions.end((Entity) (Object) this);
        Movement.moved((Entity) (Object) this);
    }

    /** The first two calls only feel for an edge while sneaking, the last one tries to step up. */
    @ModifyExpressionValue(method = "move", at = @At(value = "INVOKE", ordinal = 2,
            target = "Lnet/minecraft/world/World;getEntityCollisions(Lnet/minecraft/entity/Entity;Lnet/minecraft/util/math/Box;)Ljava/util/List;"))
    private List<?> blackbox$among(List<?> found, double dx, double dy, double dz) {
        Collisions.among((Entity) (Object) this, found, dx, dy, dz);
        return found;
    }

    @Inject(method = "setPosition", at = @At("RETURN"))
    private void blackbox$positionSet(double x, double y, double z, CallbackInfo ci) {
        Movement.positionSet((Entity) (Object) this);
    }

    @WrapMethod(method = "setVehicle")
    private void blackbox$vehicle(Entity vehicle, Operation<Void> original) {
        if (!Movement.isMe((Entity) (Object) this)) {
            original.call(vehicle);
            return;
        }
        String outer = Movement.relocate("vehicle");
        try {
            original.call(vehicle);
        } finally {
            Movement.relocated(outer);
        }
    }

    @WrapOperation(method = "baseTick", at = @At(value = "INVOKE", target = "Lnet/minecraft/entity/Entity;damage(Lnet/minecraft/entity/Entity;I)Z"))
    private boolean blackbox$burning(Entity self, Entity by, int amount, Operation<Boolean> original) {
        Damage.cause("burning");
        try {
            return original.call(self, by, amount);
        } finally {
            Damage.cause(null);
        }
    }

    @WrapOperation(method = "setOnFire", at = @At(value = "INVOKE", target = "Lnet/minecraft/entity/Entity;damage(Lnet/minecraft/entity/Entity;I)Z"))
    private boolean blackbox$lava(Entity self, Entity by, int amount, Operation<Boolean> original) {
        Damage.cause("lava");
        try {
            return original.call(self, by, amount);
        } finally {
            Damage.cause(null);
        }
    }

    /** Standing in fire or lava. */
    @WrapOperation(method = "move", at = @At(value = "INVOKE", target = "Lnet/minecraft/entity/Entity;damage(I)V"))
    private void blackbox$fire(Entity self, int amount, Operation<Void> original) {
        Damage.cause("fire");
        try {
            original.call(self, amount);
        } finally {
            Damage.cause(null);
        }
    }

    @WrapOperation(method = "onStruckByLightning", at = @At(value = "INVOKE", target = "Lnet/minecraft/entity/Entity;damage(I)V"))
    private void blackbox$lightning(Entity self, int amount, Operation<Void> original) {
        Damage.cause("lightning");
        try {
            original.call(self, amount);
        } finally {
            Damage.cause(null);
        }
    }

    @Override
    public long blackbox$born() {
        return this.blackbox$born;
    }

    @Override
    public void blackbox$born(long event) {
        this.blackbox$born = event;
    }
}
