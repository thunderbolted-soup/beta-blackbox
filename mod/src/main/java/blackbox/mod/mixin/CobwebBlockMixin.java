package blackbox.mod.mixin;

import blackbox.mod.Interactions;
import net.minecraft.block.CobwebBlock;
import net.minecraft.entity.Entity;
import net.minecraft.world.World;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(CobwebBlock.class)
abstract class CobwebBlockMixin {
    @Inject(method = "onEntityCollision", at = @At("HEAD"))
    private void blackbox$stuck(World world, int x, int y, int z, Entity entity, CallbackInfo ci) {
        Interactions.touched("web", world, x, y, z, entity);
    }
}
