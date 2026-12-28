package blackbox.mod.mixin;

import blackbox.mod.Interactions;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.item.ItemStack;
import net.minecraft.item.MapItem;
import net.minecraft.world.World;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(MapItem.class)
abstract class MapItemMixin {
    @Inject(method = "onCraft", at = @At("RETURN"))
    private void blackbox$made(ItemStack stack, World world, PlayerEntity player, CallbackInfo ci) {
        Interactions.map(stack, player);
    }
}
