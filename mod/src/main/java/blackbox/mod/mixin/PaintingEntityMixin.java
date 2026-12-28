package blackbox.mod.mixin;

import blackbox.mod.Interactions;
import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.entity.Entity;
import net.minecraft.entity.decoration.painting.PaintingEntity;
import net.minecraft.world.World;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(PaintingEntity.class)
abstract class PaintingEntityMixin {
    @WrapMethod(method = "damage")
    private boolean blackbox$torn(Entity by, int amount, Operation<Boolean> original) {
        Interactions.Doing doing = ((Entity) (Object) this).dead ? null : Interactions.painting((Entity) (Object) this, "knocked_down", by);
        try {
            return original.call(by, amount);
        } finally {
            Interactions.done(doing);
        }
    }

    @WrapOperation(method = "tick", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/World;spawnEntity(Lnet/minecraft/entity/Entity;)Z"))
    private boolean blackbox$fell(World world, Entity item, Operation<Boolean> original) {
        Interactions.Doing doing = Interactions.painting((Entity) (Object) this, "fell_off", null);
        try {
            return original.call(world, item);
        } finally {
            Interactions.done(doing);
        }
    }
}
