package blackbox.mod.mixin;

import blackbox.mod.BlockChanges;
import blackbox.mod.Interactions;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.block.FarmlandBlock;
import net.minecraft.entity.Entity;
import net.minecraft.world.World;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(FarmlandBlock.class)
abstract class FarmlandBlockMixin {
    @WrapOperation(method = "onSteppedOn", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/World;setBlock(IIII)Z"))
    private boolean blackbox$trample(World self, int x, int y, int z, int id, Operation<Boolean> original, World world, int blockX, int blockY, int blockZ, Entity entity) {
        String outer = Interactions.trampled(world, x, y, z, entity);
        try {
            return original.call(self, x, y, z, id);
        } finally {
            BlockChanges.acted(outer);
            Interactions.trampledDone();
        }
    }
}
