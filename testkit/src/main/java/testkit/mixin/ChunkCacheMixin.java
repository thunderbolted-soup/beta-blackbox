package testkit.mixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import net.minecraft.world.chunk.Chunk;
import net.minecraft.world.chunk.ChunkCache;
import org.spongepowered.asm.mixin.Mixin;
import testkit.Lookups;

/** With -Dtestkit.lookups=true counts chunk lookups that gave another chunk than asked. */
@Mixin(value = ChunkCache.class, priority = 2000)
abstract class ChunkCacheMixin {
    @WrapMethod(method = "getChunk")
    private Chunk testkit$checked(int x, int z, Operation<Chunk> original) {
        Chunk found = original.call(x, z);
        if (Lookups.ON) Lookups.got(found, x, z);
        return found;
    }
}
