package blackbox.mod.mixin;

import blackbox.mod.Mechanics;
import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import net.minecraft.world.chunk.Chunk;
import net.minecraft.world.chunk.ChunkCache;
import net.minecraft.world.chunk.ChunkSource;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Chunks that are read, made, decorated and written. */
@Mixin(ChunkCache.class)
abstract class LandMixin {
    @Shadow public abstract boolean isChunkLoaded(int x, int z);

    @WrapMethod(method = "loadChunk")
    private Chunk blackbox$load(int x, int z, Operation<Chunk> original) {
        long began = this.isChunkLoaded(x, z) ? -1 : Mechanics.chunkBegins();
        Chunk chunk = original.call(x, z);
        Mechanics.chunk(x, z, began);
        return chunk;
    }

    @Inject(method = "loadChunkFromStorage", at = @At("RETURN"))
    private void blackbox$read(int x, int z, CallbackInfoReturnable<Chunk> cir) {
        Mechanics.read(cir.getReturnValue());
    }

    @Inject(method = "saveChunk", at = @At("RETURN"))
    private void blackbox$written(Chunk chunk, CallbackInfo ci) {
        Mechanics.writes();
    }
}
