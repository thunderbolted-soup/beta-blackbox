package blackbox.mod.mixin;

import blackbox.mod.Interactions;
import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.item.FishingRodItem;
import net.minecraft.item.ItemStack;
import net.minecraft.world.World;
import org.spongepowered.asm.mixin.Mixin;

@Mixin(FishingRodItem.class)
abstract class FishingRodItemMixin {
    @WrapMethod(method = "use")
    private ItemStack blackbox$rod(ItemStack stack, World world, PlayerEntity user, Operation<ItemStack> original) {
        Interactions.Doing doing = Interactions.rod(user);
        try {
            return original.call(stack, world, user);
        } finally {
            Interactions.rodUsed(doing, user);
        }
    }
}
