package blackbox.mod.mixin;

import blackbox.mod.Guard;
import net.minecraft.client.render.block.entity.BlockEntityRenderDispatcher;
import net.minecraft.client.render.block.entity.BlockEntityRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Looking a renderer up can add to the map that the game walks. */
@Mixin(BlockEntityRenderDispatcher.class)
abstract class BlockEntityRenderDispatcherGuard {
    @Inject(method = "getRenderer(Ljava/lang/Class;)Lnet/minecraft/client/render/block/entity/BlockEntityRenderer;", at = @At("HEAD"))
    private void blackbox$renderer(Class<?> type, CallbackInfoReturnable<BlockEntityRenderer> cir) {
        Guard.renderers(this, type);
    }
}
