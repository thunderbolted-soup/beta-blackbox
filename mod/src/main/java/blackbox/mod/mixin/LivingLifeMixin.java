package blackbox.mod.mixin;

import blackbox.mod.Mobs;
import blackbox.mod.Spawns;
import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import net.minecraft.entity.Entity;
import net.minecraft.entity.LivingEntity;
import net.minecraft.util.hit.HitResult;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.World;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(LivingEntity.class)
abstract class LivingLifeMixin {
    @WrapOperation(method = "canSee", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/World;raycast(Lnet/minecraft/util/math/Vec3d;Lnet/minecraft/util/math/Vec3d;)Lnet/minecraft/util/hit/HitResult;"))
    private HitResult blackbox$looked(World world, Vec3d from, Vec3d to, Operation<HitResult> original, @Local(argsOnly = true) Entity at) {
        HitResult wall = original.call(world, from, to);
        Mobs.looked((LivingEntity) (Object) this, at, wall);
        return wall;
    }

    @WrapMethod(method = "tryDespawn")
    private void blackbox$despawn(Operation<Void> original) {
        Spawns.despawning((LivingEntity) (Object) this);
        try {
            original.call();
        } finally {
            Spawns.despawning(null);
        }
    }
}
