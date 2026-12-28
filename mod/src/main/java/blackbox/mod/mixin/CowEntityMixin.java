package blackbox.mod.mixin;

import blackbox.mod.States;
import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import net.minecraft.entity.passive.CowEntity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;

@Mixin(CowEntity.class)
abstract class CowEntityMixin {
    @WrapMethod(method = "interact")
    private boolean blackbox$milked(PlayerEntity player, Operation<Boolean> original) {
        ItemStack held = player.inventory.getSelectedItem();
        boolean bucket = held != null && held.itemId == Item.BUCKET.id, done = original.call(player);
        if (bucket && done) States.became((CowEntity) (Object) this, "milked", "by", player);
        return done;
    }
}
