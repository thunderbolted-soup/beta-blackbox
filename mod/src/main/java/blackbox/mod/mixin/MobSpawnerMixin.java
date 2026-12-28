package blackbox.mod.mixin;

import blackbox.mod.Spawns;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.block.entity.MobSpawnerBlockEntity;
import net.minecraft.entity.Entity;
import net.minecraft.world.World;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(MobSpawnerBlockEntity.class)
abstract class MobSpawnerMixin {
    @WrapOperation(method = "tick", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/World;spawnEntity(Lnet/minecraft/entity/Entity;)Z"))
    private boolean blackbox$spawns(World world, Entity entity, Operation<Boolean> original) {
        MobSpawnerBlockEntity self = (MobSpawnerBlockEntity) (Object) this;
        Spawns.spawner(self.x, self.y, self.z);
        return original.call(world, entity);
    }
}
