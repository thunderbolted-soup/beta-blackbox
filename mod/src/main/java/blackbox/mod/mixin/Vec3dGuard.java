package blackbox.mod.mixin;

import blackbox.mod.Guard;
import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import net.minecraft.util.math.Vec3d;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** The pool of ready objects: with two threads in it, both get the same object. */
@Mixin(Vec3d.class)
abstract class Vec3dGuard {
    /** Reading the counter is where the pool begins. The value stays what it was; unlike @Inject this makes no object. */
    @ModifyExpressionValue(method = "createCached", at = @At(value = "FIELD", target = "Lnet/minecraft/util/math/Vec3d;cacheCount:I", ordinal = 0))
    private static int blackbox$taken(int count) {
        Guard.vecPool();
        return count;
    }

    @Inject(method = {"resetCacheCount", "clearCache"}, at = @At("HEAD"))
    private static void blackbox$reset(CallbackInfo ci) {
        Guard.vecPool();
    }
}
