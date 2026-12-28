package blackbox.mod.mixin;

import blackbox.mod.BlockChanges;
import blackbox.mod.Interactions;
import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import net.minecraft.client.SingleplayerInteractionManager;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(SingleplayerInteractionManager.class)
abstract class SingleplayerInteractionManagerMixin {
    @Shadow private float blockBreakingProgress;

    @WrapMethod(method = "attackBlock")
    private void blackbox$hit(int x, int y, int z, int side, Operation<Void> original) {
        Interactions.Doing doing = Interactions.hitBlock(x, y, z, side);
        String outer = BlockChanges.iAct();
        try {
            original.call(x, y, z, side);
        } finally {
            BlockChanges.acted(outer);
            Interactions.hitBlockDone(doing);
        }
    }

    @WrapMethod(method = "breakBlock")
    private boolean blackbox$break(int x, int y, int z, int side, Operation<Boolean> original) {
        Interactions.Doing doing = Interactions.breakBlock(x, y, z);
        String outer = BlockChanges.iAct();
        boolean done = false;
        try {
            return done = original.call(x, y, z, side);
        } finally {
            BlockChanges.acted(outer);
            Interactions.brokeBlock(doing, done);
        }
    }

    @Inject(method = "processBlockBreakingAction", at = @At("RETURN"))
    private void blackbox$dig(int x, int y, int z, int side, CallbackInfo ci) {
        Interactions.dug(x, y, z, this.blockBreakingProgress);
    }

    @Inject(method = "cancelBlockBreaking", at = @At("HEAD"))
    private void blackbox$cancel(CallbackInfo ci) {
        Interactions.cancelled();
    }
}
