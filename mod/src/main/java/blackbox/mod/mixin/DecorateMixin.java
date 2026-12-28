package blackbox.mod.mixin;

import blackbox.mod.Chunks;
import blackbox.mod.Mechanics;
import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import net.minecraft.world.chunk.ChunkCache;
import net.minecraft.world.chunk.ChunkSource;
import org.spongepowered.asm.mixin.Mixin;

/** Trees, ore and lakes of new land. It can go on inside itself: a decoration loads the next chunk. */
@Mixin(ChunkCache.class)
abstract class DecorateMixin {
    @WrapMethod(method = "decorate")
    private void blackbox$decorate(ChunkSource source, int x, int z, Operation<Void> original) {
        Chunks.decorating++;
        Mechanics.decorates();
        try {
            original.call(source, x, z);
        } finally {
            Chunks.decorating--;
            Mechanics.decorated(x, z);
        }
    }
}
