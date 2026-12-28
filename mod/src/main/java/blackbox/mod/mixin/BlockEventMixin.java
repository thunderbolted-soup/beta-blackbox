package blackbox.mod.mixin;

import blackbox.mod.Born;
import blackbox.mod.Causes;
import net.minecraft.world.BlockEvent;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** A scheduled block tick remembers which event asked for it. */
@Mixin(BlockEvent.class)
abstract class BlockEventMixin implements Born {
    @Unique private long blackbox$born;

    @Inject(method = "<init>", at = @At("RETURN"))
    private void blackbox$made(CallbackInfo ci) {
        this.blackbox$born = Causes.now();
    }

    @Override
    public long blackbox$born() {
        return this.blackbox$born;
    }

    @Override
    public void blackbox$born(long event) {
        this.blackbox$born = event;
    }
}
