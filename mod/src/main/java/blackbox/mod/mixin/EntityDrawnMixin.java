package blackbox.mod.mixin;

import blackbox.mod.Renders;
import net.minecraft.client.render.entity.EntityRenderDispatcher;
import net.minecraft.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Behind everybody who may have stopped it. */
@Mixin(EntityRenderDispatcher.class)
abstract class EntityDrawnMixin {
    @Inject(method = "render(Lnet/minecraft/entity/Entity;DDDFF)V", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/render/entity/EntityRenderer;render(Lnet/minecraft/entity/Entity;DDDFF)V"))
    private void blackbox$drawn(Entity entity, double x, double y, double z, float yaw, float delta, CallbackInfo ci) {
        Renders.drew(entity);
    }
}
