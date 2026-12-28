package blackbox.mod.mixin;

import blackbox.mod.Interactions;
import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import net.minecraft.block.CakeBlock;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.world.World;
import org.spongepowered.asm.mixin.Mixin;

@Mixin(CakeBlock.class)
abstract class CakeBlockMixin {
    @WrapMethod(method = "tryEat")
    private void blackbox$eat(World world, int x, int y, int z, PlayerEntity player, Operation<Void> original) {
        Interactions.Doing doing = Interactions.cake(world, x, y, z, player);
        int before = doing == null ? 0 : world.getBlockMeta(x, y, z);
        try {
            original.call(world, x, y, z, player);
        } finally {
            Interactions.ateCake(doing, world, x, y, z, player, before);
        }
    }
}
