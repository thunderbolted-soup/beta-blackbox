package blackbox.mod.mixin;

import blackbox.mod.Movement;
import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import net.minecraft.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Whoever bumps into the player gives them a push, and so does running water. */
@Mixin(Entity.class)
abstract class PushMixin {
    @WrapMethod(method = "checkWaterCollisions")
    private boolean blackbox$current(Operation<Boolean> original) {
        if (!Movement.isMe((Entity) (Object) this)) return original.call();
        double x = ((Entity) (Object) this).velocityX, y = ((Entity) (Object) this).velocityY, z = ((Entity) (Object) this).velocityZ;
        boolean wet = original.call();
        Movement.flows(x, y, z);
        return wet;
    }

    @Inject(method = "addVelocity", at = @At("HEAD"))
    private void blackbox$pushed(double x, double y, double z, CallbackInfo ci) {
        if (Movement.isMe((Entity) (Object) this)) Movement.nudged(x, y, z);
    }
}
