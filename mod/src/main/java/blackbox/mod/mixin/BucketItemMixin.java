package blackbox.mod.mixin;

import blackbox.mod.Interactions;
import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.item.BucketItem;
import net.minecraft.item.ItemStack;
import net.minecraft.world.World;
import org.spongepowered.asm.mixin.Mixin;

@Mixin(BucketItem.class)
abstract class BucketItemMixin {
    @WrapMethod(method = "use")
    private ItemStack blackbox$use(ItemStack stack, World world, PlayerEntity user, Operation<ItemStack> original) {
        Interactions.Doing doing = Interactions.bucket(user, stack);
        ItemStack now = stack;
        try {
            return now = original.call(stack, world, user);
        } finally {
            Interactions.usedBucket(doing, stack, now);
        }
    }
}
