package blackbox.mod.mixin;

import blackbox.mod.Paths;
import blackbox.mod.Spawns;
import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import net.minecraft.entity.Entity;
import net.minecraft.entity.ai.pathing.Path;
import net.minecraft.world.World;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.List;

@Mixin(World.class)
abstract class WorldLifeMixin {
    @WrapMethod(method = "findPath(Lnet/minecraft/entity/Entity;Lnet/minecraft/entity/Entity;F)Lnet/minecraft/entity/ai/pathing/Path;")
    private Path blackbox$pathTo(Entity who, Entity target, float range, Operation<Path> original) {
        long began = Paths.begin(who);
        Path found = original.call(who, target, range);
        Paths.end(who, began, target, target.x, target.boundingBox.minY, target.z, found);
        return found;
    }

    @WrapMethod(method = "findPath(Lnet/minecraft/entity/Entity;IIIF)Lnet/minecraft/entity/ai/pathing/Path;")
    private Path blackbox$pathTo(Entity who, int x, int y, int z, float range, Operation<Path> original) {
        long began = Paths.begin(who);
        Path found = original.call(who, x, y, z, range);
        Paths.end(who, began, null, x + 0.5F, y + 0.5F, z + 0.5F, found);
        return found;
    }

    @Inject(method = "addEntities", at = @At("RETURN"))
    private void blackbox$loaded(List<?> entities, CallbackInfo ci) {
        Spawns.loaded(entities);
    }

    @Inject(method = "notifyEntityRemoved", at = @At("HEAD"))
    private void blackbox$removed(Entity entity, CallbackInfo ci) {
        Spawns.removed(entity);
    }
}
