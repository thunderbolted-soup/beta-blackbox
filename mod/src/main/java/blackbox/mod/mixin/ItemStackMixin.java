package blackbox.mod.mixin;

import blackbox.mod.Interactions;
import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import net.minecraft.entity.Entity;
import net.minecraft.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;

@Mixin(ItemStack.class)
abstract class ItemStackMixin {
    @Shadow public int count;

    @WrapMethod(method = "damage")
    private void blackbox$worn(int amount, Entity owner, Operation<Void> original) {
        int before = this.count;
        original.call(amount, owner);
        if (this.count < before) Interactions.toolBroke((ItemStack) (Object) this, owner);
    }
}
