package testkit.mixin;

import net.minecraft.world.LightType;
import net.minecraft.world.World;
import net.minecraft.world.chunk.Chunk;
import net.modificationstation.stationapi.impl.world.chunk.FlattenedChunk;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import testkit.LightTruth;

/** Light that changes and changes back within one tick: nobody who looks once a tick would see it. */
@Mixin(FlattenedChunk.class)
abstract class LightWritten extends Chunk {
    private LightWritten(World world, int x, int z) {
        super(world, x, z);
    }

    @Inject(method = "setLight", at = @At("HEAD"))
    private void testkit$written(LightType type, int x, int y, int z, int light, CallbackInfo ci) {
        if (LightTruth.EVERY > 0 && this.getLight(type, x, y, z) != light) LightTruth.touched(this, type, x, y, z);
    }
}
