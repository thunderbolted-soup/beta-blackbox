package blackbox.mod.mixin;

import blackbox.mod.Guard;
import net.minecraft.block.entity.BlockEntity;
import net.minecraft.world.LightType;
import net.minecraft.world.World;
import net.minecraft.world.chunk.Chunk;
import net.modificationstation.stationapi.api.block.BlockState;
import net.modificationstation.stationapi.impl.world.chunk.ChunkSection;
import net.modificationstation.stationapi.impl.world.chunk.FlattenedChunk;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Every chunk of the single player world is one of these, and every write of a block or of light ends here. */
@Mixin(FlattenedChunk.class)
abstract class FlattenedChunkGuard extends Chunk {
    private FlattenedChunkGuard(World world, int x, int z) {
        super(world, x, z);
    }

    @Inject(method = "setBlockState(IIILnet/modificationstation/stationapi/api/block/BlockState;)Lnet/modificationstation/stationapi/api/block/BlockState;",
            at = @At("HEAD"), remap = false)
    private void blackbox$block(int x, int y, int z, BlockState state, CallbackInfoReturnable<BlockState> cir) {
        Guard.block(this, x, y, z);
    }

    @Inject(method = "setBlockState(IIILnet/modificationstation/stationapi/api/block/BlockState;I)Lnet/modificationstation/stationapi/api/block/BlockState;",
            at = @At("HEAD"), remap = false)
    private void blackbox$blockAndMeta(int x, int y, int z, BlockState state, int meta, CallbackInfoReturnable<BlockState> cir) {
        Guard.block(this, x, y, z);
    }

    @Inject(method = "setBlockMeta", at = @At("HEAD"))
    private void blackbox$meta(int x, int y, int z, int meta, CallbackInfo ci) {
        Guard.block(this, x, y, z);
    }

    @Inject(method = "setBlockEntity", at = @At("HEAD"))
    private void blackbox$blockEntity(int x, int y, int z, BlockEntity entity, CallbackInfo ci) {
        Guard.blockEntity(this, x, y, z);
    }

    @Inject(method = "setLight", at = @At("HEAD"))
    private void blackbox$light(LightType type, int x, int y, int z, int light, CallbackInfo ci) {
        Guard.light(this, x, y, z);
    }

    @Inject(method = "getOrCreateSection", remap = false,
            at = @At(value = "NEW", target = "net/modificationstation/stationapi/impl/world/chunk/ChunkSection"))
    private void blackbox$section(int y, boolean fillSkyLight, CallbackInfoReturnable<ChunkSection> cir) {
        Guard.section(this, y);
    }
}
