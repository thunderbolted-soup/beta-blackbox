package blackbox.mod.mixin;

import blackbox.mod.Movement;
import net.minecraft.entity.Entity;
import net.minecraft.entity.vehicle.MinecartEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Who is touching whom, for the push that comes of it. */
@Mixin({Entity.class, MinecartEntity.class})
abstract class ContactMixin {
    @Inject(method = "onCollision", at = @At("HEAD"))
    private void blackbox$touches(Entity other, CallbackInfo ci) {
        Movement.touches((Entity) (Object) this, other);
    }

    @Inject(method = "onCollision", at = @At("RETURN"))
    private void blackbox$touched(Entity other, CallbackInfo ci) {
        Movement.touches(null, null);
    }
}
