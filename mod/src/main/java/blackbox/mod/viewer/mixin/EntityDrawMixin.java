package blackbox.mod.viewer.mixin;

import blackbox.mod.viewer.Viewer;
import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import net.minecraft.client.render.entity.EntityRenderDispatcher;
import net.minecraft.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;

/** An entity of a mod may be missing something here that it had in the game that was recorded. */
@Mixin(EntityRenderDispatcher.class)
abstract class EntityDrawMixin {
    @WrapMethod(method = "render(Lnet/minecraft/entity/Entity;F)V")
    private void blackbox$draw(Entity entity, float partial, Operation<Void> original) {
        if (Viewer.on()) Viewer.draw(entity, () -> original.call(entity, partial));
        else original.call(entity, partial);
    }
}
