package blackbox.mod.mixin;

import blackbox.mod.Looks;
import net.minecraft.entity.data.DataTracker;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(DataTracker.class)
abstract class DataTrackerMixin implements Looks.Tracked {
    @Unique private int blackbox$changes;

    @Inject(method = "set", at = @At(value = "INVOKE", target = "Lnet/minecraft/entity/data/DataTrackerEntry;setDirty(Z)V"))
    private void blackbox$changed(int id, Object value, CallbackInfo ci) {
        this.blackbox$changes++;
    }

    @Override
    public int blackbox$changes() {
        return this.blackbox$changes;
    }
}
