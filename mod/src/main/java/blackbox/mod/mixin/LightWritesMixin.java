package blackbox.mod.mixin;

import blackbox.mod.Lights;
import net.minecraft.world.LightType;
import net.minecraft.world.World;
import net.minecraft.world.chunk.Chunk;
import net.modificationstation.stationapi.impl.world.chunk.FlattenedChunk;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Every way there is to write light, from any thread: thousands of times a tick, so there is nothing here but a mark. */
@Mixin(value = FlattenedChunk.class, priority = 1500)
abstract class LightWritesMixin extends Chunk {
    private LightWritesMixin(World world, int x, int z) {
        super(world, x, z);
    }

    @Inject(method = "setLight", at = @At("RETURN"))
    private void blackbox$lit(LightType type, int x, int y, int z, int light, CallbackInfo ci) {
        Lights.written(this, type, y);
    }

    @Inject(method = "updateHeightMap", at = @At("RETURN"), remap = false)
    private void blackbox$lit(int x, int y, int z, CallbackInfo ci) {
        Lights.column(this);
    }

    @Inject(method = "populateHeightMap", at = @At("RETURN"))
    private void blackbox$lit(CallbackInfo ci) {
        Lights.column(this);
    }
}
