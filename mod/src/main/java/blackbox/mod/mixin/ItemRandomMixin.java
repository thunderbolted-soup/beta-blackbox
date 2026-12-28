package blackbox.mod.mixin;

import blackbox.mod.WatchedRandom;
import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import java.util.Random;
import net.minecraft.item.Item;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** The one generator that all items share. */
@Mixin(Item.class)
abstract class ItemRandomMixin {
    @ModifyExpressionValue(method = "<clinit>", at = @At(value = "NEW", target = "()Ljava/util/Random;"))
    private static Random blackbox$random(Random plain) {
        return WatchedRandom.before(plain, "item");
    }
}
