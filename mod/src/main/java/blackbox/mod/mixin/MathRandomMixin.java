package blackbox.mod.mixin;

import blackbox.mod.Mechanics;
import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import net.minecraft.entity.ItemEntity;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.TntEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** Math.random() decides where a thing jumps out of a block and where TNT hops. */
@Mixin({LivingEntity.class, ItemEntity.class, TntEntity.class})
abstract class MathRandomMixin {
    @ModifyExpressionValue(method = "<init>*", at = @At(value = "INVOKE", target = "Ljava/lang/Math;random()D"))
    private double blackbox$random(double number) {
        Mechanics.drawnByMath(number);
        return number;
    }
}
