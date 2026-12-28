package blackbox.mod.mixin;

import blackbox.mod.Damage;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.block.CactusBlock;
import net.minecraft.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(CactusBlock.class)
abstract class CactusBlockMixin {
    @WrapOperation(method = "onEntityCollision", at = @At(value = "INVOKE", target = "Lnet/minecraft/entity/Entity;damage(Lnet/minecraft/entity/Entity;I)Z"))
    private boolean blackbox$cactus(Entity victim, Entity by, int amount, Operation<Boolean> original) {
        Damage.cause("cactus");
        try {
            return original.call(victim, by, amount);
        } finally {
            Damage.cause(null);
        }
    }
}
