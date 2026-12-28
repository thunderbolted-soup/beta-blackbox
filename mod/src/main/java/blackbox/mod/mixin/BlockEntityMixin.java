package blackbox.mod.mixin;

import blackbox.mod.Tiles;
import net.minecraft.block.entity.BlockEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** The chunk calls the last two when it gets one and when it gives one up. */
@Mixin(BlockEntity.class)
abstract class BlockEntityMixin implements Tiles.Owner {
    @Unique private Tiles.Kept blackbox$kept;

    @Override
    public Tiles.Kept blackbox$kept() {
        if (this.blackbox$kept == null) this.blackbox$kept = new Tiles.Kept();
        return this.blackbox$kept;
    }

    @Inject(method = {"markDirty", "cancelRemoval", "markRemoved"}, at = @At("HEAD"))
    private void blackbox$touched(CallbackInfo ci) {
        Tiles.touched((BlockEntity) (Object) this);
    }
}
