package blackbox.mod.mixin;

import blackbox.mod.Guard;
import blackbox.mod.WatchedRandom;
import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import net.minecraft.entity.Entity;
import net.minecraft.util.math.Box;
import net.minecraft.world.LightType;
import net.minecraft.world.World;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.List;
import java.util.Random;

/** The priority puts this behind Shineko, which takes light updates into a queue made for several threads. */
@Mixin(value = World.class, priority = 1500)
abstract class WorldGuard {
    @ModifyExpressionValue(method = "<init>*", at = @At(value = "NEW", target = "()Ljava/util/Random;", ordinal = 1))
    private Random blackbox$random(Random plain) {
        return new WatchedRandom(WatchedRandom.WORLD);
    }

    @Inject(method = "scheduleBlockUpdate", at = @At("HEAD"))
    private void blackbox$tickQueue(int x, int y, int z, int id, int rate, CallbackInfo ci) {
        Guard.tickQueue(x, y, z);
    }

    @Inject(method = "queueLightUpdate(Lnet/minecraft/world/LightType;IIIIIIZ)V", at = @At("HEAD"))
    private void blackbox$lightQueue(LightType type, int x, int y, int z, int maxX, int maxY, int maxZ, boolean merge, CallbackInfo ci) {
        Guard.lightQueue(x, y, z);
    }

    @Inject(method = {"spawnEntity", "spawnGlobalEntity"}, at = @At("HEAD"))
    private void blackbox$entity(Entity entity, CallbackInfoReturnable<Boolean> cir) {
        Guard.entity(entity);
    }

    @Inject(method = {"addEntities", "unloadEntities"}, at = @At("HEAD"))
    private void blackbox$entities(List<Entity> entities, CallbackInfo ci) {
        Guard.entity(null);
    }

    @Inject(method = {"getEntityCollisions", "getEntities(Lnet/minecraft/entity/Entity;Lnet/minecraft/util/math/Box;)Ljava/util/List;"}, at = @At("HEAD"))
    private void blackbox$collisions(Entity entity, Box box, CallbackInfoReturnable<List<?>> cir) {
        Guard.collisions();
    }
}
