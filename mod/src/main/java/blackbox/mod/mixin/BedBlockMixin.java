package blackbox.mod.mixin;

import blackbox.mod.Interactions;
import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import net.minecraft.block.BedBlock;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.world.World;
import org.spongepowered.asm.mixin.Mixin;

@Mixin(BedBlock.class)
abstract class BedBlockMixin {
    @WrapMethod(method = "onUse")
    private boolean blackbox$use(World world, int x, int y, int z, PlayerEntity player, Operation<Boolean> original) {
        Interactions.Doing doing = Interactions.useBed(world, x, y, z, player);
        try {
            return original.call(world, x, y, z, player);
        } finally {
            Interactions.usedBed(doing, world, x, y, z, player);
        }
    }
}
