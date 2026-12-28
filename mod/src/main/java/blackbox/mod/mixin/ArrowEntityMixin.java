package blackbox.mod.mixin;

import blackbox.mod.Inventories;
import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import net.minecraft.entity.Entity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.entity.projectile.ArrowEntity;
import net.minecraft.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;

@Mixin(ArrowEntity.class)
abstract class ArrowEntityMixin {
    @WrapMethod(method = "onPlayerInteraction")
    private void blackbox$pickup(PlayerEntity player, Operation<Void> original) {
        Entity self = (Entity) (Object) this;
        boolean before = self.dead;
        Object touching = Inventories.touching(self, player);
        try {
            original.call(player);
        } finally {
            Inventories.touched(touching, self, new ItemStack(net.minecraft.item.Item.ARROW), self.dead && !before ? 1 : 0, 0);
        }
    }
}
