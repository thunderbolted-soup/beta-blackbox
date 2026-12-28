package blackbox.mod.mixin;

import blackbox.mod.Guard;
import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import net.minecraft.world.chunk.Chunk;
import net.minecraft.world.chunk.ChunkCache;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * The hooks sit on the reads of the map themselves. Halite answers other threads before that, and
 * the game thread mostly finds its chunk in Halite's cache and never pays. Shineko puts a map of its own in place of
 * the vanilla one, hence two targets. The values stay what they were.
 */
@Mixin(value = ChunkCache.class, priority = 1500)
abstract class ChunkCacheGuard {
    @ModifyExpressionValue(method = "getChunk", at = {
            @At(value = "INVOKE", target = "Ljava/util/Map;get(Ljava/lang/Object;)Ljava/lang/Object;", remap = false),
            @At(value = "INVOKE", target = "Lit/unimi/dsi/fastutil/ints/Int2ObjectMap;get(I)Ljava/lang/Object;", remap = false)})
    private Object blackbox$get(Object found, int x, int z) {
        Guard.chunkMap(x, z);
        return found;
    }

    @ModifyExpressionValue(method = "isChunkLoaded", at = {
            @At(value = "INVOKE", target = "Ljava/util/Map;containsKey(Ljava/lang/Object;)Z", remap = false),
            @At(value = "INVOKE", target = "Lit/unimi/dsi/fastutil/ints/Int2ObjectMap;containsKey(I)Z", remap = false)})
    private boolean blackbox$isLoaded(boolean found, int x, int z) {
        Guard.chunkMap(x, z);
        return found;
    }

    @Inject(method = "loadChunk", at = @At("HEAD"))
    private void blackbox$load(int x, int z, CallbackInfoReturnable<Chunk> cir) {
        Guard.chunkLoad(x, z);
    }
}
