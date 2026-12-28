package blackbox.mod.mixin;

import blackbox.mod.Born;
import blackbox.mod.Causes;
import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import net.minecraft.block.entity.PistonBlockEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** A block on the move remembers the stroke of the piston: it pushes the player in the ticks after it. */
@Mixin(PistonBlockEntity.class)
abstract class PistonBlockEntityMixin implements Born {
    @Unique private long blackbox$born;

    @Inject(method = "<init>(IIIZZ)V", at = @At("RETURN"))
    private void blackbox$made(CallbackInfo ci) {
        this.blackbox$born = Causes.now();
    }

    @WrapMethod(method = "tick")
    private void blackbox$move(Operation<Void> original) {
        int mark = Causes.deferred(this);
        String outer = blackbox.mod.BlockChanges.does("piston");
        try {
            original.call();
        } finally {
            blackbox.mod.BlockChanges.did(outer);
            Causes.leave(mark);
        }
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
