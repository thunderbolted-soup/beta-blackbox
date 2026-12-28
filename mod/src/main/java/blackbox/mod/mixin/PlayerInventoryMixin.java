package blackbox.mod.mixin;

import blackbox.mod.Inventories;
import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.entity.player.PlayerInventory;
import net.minecraft.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(PlayerInventory.class)
abstract class PlayerInventoryMixin {
    @Shadow public PlayerEntity player;

    @WrapMethod(method = "damageArmor")
    private void blackbox$armor(int amount, Operation<Void> original) {
        Inventories.before(this.player);
        original.call(amount);
        Inventories.after(this.player, "armor_hit");
    }

    @WrapMethod(method = "dropInventory")
    private void blackbox$death(Operation<Void> original) {
        Inventories.before(this.player);
        original.call();
        Inventories.after(this.player, "death");
    }

    @Inject(method = "setCursorStack", at = @At("HEAD"))
    private void blackbox$cursor(ItemStack stack, CallbackInfo ci) {
        Inventories.put();
    }
}
