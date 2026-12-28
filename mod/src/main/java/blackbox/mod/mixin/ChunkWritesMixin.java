package blackbox.mod.mixin;

import blackbox.mod.Chunks;
import net.minecraft.world.World;
import net.minecraft.world.chunk.Chunk;
import net.modificationstation.stationapi.api.block.BlockState;
import net.modificationstation.stationapi.impl.world.chunk.FlattenedChunk;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Every write of a block ends here, whoever asks for it. What stands there is read back once the write is over: other
 * blocks may have changed in it, this one included.
 */
@Mixin(value = FlattenedChunk.class, priority = 1500)
abstract class ChunkWritesMixin extends Chunk {
    private ChunkWritesMixin(World world, int x, int z) {
        super(world, x, z);
    }

    @Inject(method = "setBlockState(IIILnet/modificationstation/stationapi/api/block/BlockState;)Lnet/modificationstation/stationapi/api/block/BlockState;",
            at = @At("RETURN"), remap = false)
    private void blackbox$written(int x, int y, int z, BlockState state, CallbackInfoReturnable<BlockState> cir) {
        if (cir.getReturnValue() != null) Chunks.changed((FlattenedChunk) (Object) this, x, y, z);
    }

    @Inject(method = "setBlockState(IIILnet/modificationstation/stationapi/api/block/BlockState;I)Lnet/modificationstation/stationapi/api/block/BlockState;",
            at = @At("RETURN"), remap = false)
    private void blackbox$written(int x, int y, int z, BlockState state, int meta, CallbackInfoReturnable<BlockState> cir) {
        if (cir.getReturnValue() != null) Chunks.changed((FlattenedChunk) (Object) this, x, y, z);
    }

    @Inject(method = "setBlockMeta", at = @At("RETURN"))
    private void blackbox$written(int x, int y, int z, int meta, CallbackInfo ci) {
        Chunks.changed((FlattenedChunk) (Object) this, x, y, z);
    }
}
