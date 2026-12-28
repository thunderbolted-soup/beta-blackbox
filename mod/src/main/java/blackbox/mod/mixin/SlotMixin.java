package blackbox.mod.mixin;

import blackbox.mod.Inventories;
import net.minecraft.item.ItemStack;
import net.minecraft.screen.slot.Slot;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Slot.class)
abstract class SlotMixin {
    @Inject(method = "setStack", at = @At("HEAD"))
    private void blackbox$put(ItemStack stack, CallbackInfo ci) {
        Inventories.put();
    }
}
