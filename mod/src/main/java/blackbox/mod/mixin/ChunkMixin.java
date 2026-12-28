package blackbox.mod.mixin;

import blackbox.mod.Chunks;
import blackbox.mod.Followed;
import blackbox.mod.Lights;
import net.minecraft.world.chunk.Chunk;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Chunk.class)
abstract class ChunkMixin implements Followed {
    @Unique private int blackbox$place = -1;

    @Override
    public int blackbox$place() {
        return this.blackbox$place;
    }

    @Override
    public void blackbox$place(int place) {
        this.blackbox$place = place;
    }

    @Unique private long blackbox$since;

    @Override
    public long blackbox$since() {
        return this.blackbox$since;
    }

    @Override
    public void blackbox$since(long since) {
        this.blackbox$since = since;
    }

    @Unique private final byte[] blackbox$marks = new byte[Lights.MARKS];

    @Override
    public byte[] blackbox$marks() {
        return this.blackbox$marks;
    }

    @Inject(method = "load", at = @At("RETURN"))
    private void blackbox$loaded(CallbackInfo ci) {
        Chunks.loaded((Chunk) (Object) this);
    }

    @Inject(method = "unload", at = @At("HEAD"))
    private void blackbox$unloaded(CallbackInfo ci) {
        Chunks.unloaded((Chunk) (Object) this);
    }
}
