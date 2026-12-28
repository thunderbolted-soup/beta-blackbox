package blackbox.mod.mixin;

import blackbox.mod.Guard;
import net.minecraft.block.Block;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** One block object serves the whole world, so its bounds are shared: a floor with wrong bounds lets the player through. */
@Mixin(Block.class)
abstract class BlockGuard {
    @Inject(method = "setBoundingBox", at = @At("HEAD"))
    private void blackbox$bounds(CallbackInfo ci) {
        Guard.bounds((Block) (Object) this);
    }
}
