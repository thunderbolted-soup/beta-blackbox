package blackbox.mod.mixin;

import blackbox.mod.Interactions;
import net.minecraft.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Entity.class)
abstract class EntityContactMixin {
    @Shadow public Entity vehicle;

    @Inject(method = "onCollision", at = @At("HEAD"))
    private void blackbox$bump(Entity other, CallbackInfo ci) {
        Interactions.bumped((Entity) (Object) this, other);
    }

    @Inject(method = "setVehicle", at = @At("RETURN"))
    private void blackbox$sat(Entity on, CallbackInfo ci) {
        Interactions.mounted((Entity) (Object) this, this.vehicle);
    }
}
