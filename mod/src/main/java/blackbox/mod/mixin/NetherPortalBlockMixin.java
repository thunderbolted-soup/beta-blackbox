package blackbox.mod.mixin;

import blackbox.mod.Interactions;
import net.minecraft.block.NetherPortalBlock;
import net.minecraft.entity.Entity;
import net.minecraft.world.World;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(NetherPortalBlock.class)
abstract class NetherPortalBlockMixin {
    @Inject(method = "onEntityCollision", at = @At("HEAD"))
    private void blackbox$inside(World world, int x, int y, int z, Entity entity, CallbackInfo ci) {
        Interactions.touched("portal", world, x, y, z, entity);
    }
}
