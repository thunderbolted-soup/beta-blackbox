package testkit.mixin;

import net.minecraft.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.Constant;
import org.spongepowered.asm.mixin.injection.ModifyConstant;

/** A small change of the rules, on purpose: "bbx diff" has to find it. -Dtestkit.jump=0.43 instead of the game's 0.42. */
@Mixin(LivingEntity.class)
abstract class Meddled {
    @ModifyConstant(method = "jump", constant = @Constant(doubleValue = 0.42F))
    private double testkit$jump(double up) {
        return Double.parseDouble(System.getProperty("testkit.jump", Double.toString(up)));
    }
}
