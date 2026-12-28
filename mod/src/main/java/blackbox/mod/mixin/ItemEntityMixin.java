package blackbox.mod.mixin;

import blackbox.mod.Inventories;
import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import net.minecraft.entity.Entity;
import net.minecraft.entity.ItemEntity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;

@Mixin(ItemEntity.class)
abstract class ItemEntityMixin {
    @Shadow public ItemStack stack;
    @Shadow public int pickupDelay;

    @WrapMethod(method = "onPlayerInteraction")
    private void blackbox$pickup(PlayerEntity player, Operation<Void> original) {
        if (this.pickupDelay > 0) {
            original.call(player);
            return;
        }
        Object touching = Inventories.touching((Entity) (Object) this, player);
        int before = this.stack.count;
        try {
            original.call(player);
        } finally {
            Inventories.touched(touching, (Entity) (Object) this, this.stack, before - this.stack.count, this.stack.count);
        }
    }
}
