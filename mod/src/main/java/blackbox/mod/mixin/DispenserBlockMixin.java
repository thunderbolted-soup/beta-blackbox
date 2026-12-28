package blackbox.mod.mixin;

import blackbox.mod.Interactions;
import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import net.minecraft.block.DispenserBlock;
import net.minecraft.item.ItemStack;
import net.minecraft.world.World;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;

import java.util.Random;

@Mixin(DispenserBlock.class)
abstract class DispenserBlockMixin {
    @Unique private static ItemStack blackbox$out;

    @WrapMethod(method = "dispense")
    private void blackbox$dispense(World world, int x, int y, int z, Random random, Operation<Void> original) {
        Interactions.Doing doing = Interactions.dispense(world, x, y, z);
        blackbox$out = null;
        try {
            original.call(world, x, y, z, random);
        } finally {
            Interactions.dispensed(doing, blackbox$out);
        }
    }

    @ModifyExpressionValue(method = "dispense", at = @At(value = "INVOKE", target = "Lnet/minecraft/block/entity/DispenserBlockEntity;getItemToDispense()Lnet/minecraft/item/ItemStack;"))
    private ItemStack blackbox$item(ItemStack out) {
        return blackbox$out = out;
    }
}
