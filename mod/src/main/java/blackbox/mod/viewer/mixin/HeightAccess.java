package blackbox.mod.viewer.mixin;

import net.modificationstation.stationapi.impl.world.chunk.FlattenedChunk;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

/** One column: the game only works out all 256 at once. */
@Mixin(value = FlattenedChunk.class, remap = false)
public interface HeightAccess {
    @Invoker(value = "setShortHeight", remap = false)
    void blackbox$height(int x, int z, short height);
}
