package blackbox.mod.mixin;

import blackbox.mod.Blackbox;
import blackbox.mod.Causes;
import blackbox.mod.Inputs;
import blackbox.mod.Movement;
import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import net.minecraft.client.Minecraft;
import net.minecraft.util.crash.CrashReport;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Minecraft.class)
abstract class MinecraftMixin {
    @Inject(method = "tick", at = @At("HEAD"))
    private void blackbox$begin(CallbackInfo ci) {
        Blackbox.beginTick((Minecraft) (Object) this);
    }

    @Inject(method = "tick", at = @At("RETURN"))
    private void blackbox$end(CallbackInfo ci) {
        Blackbox.endTick((Minecraft) (Object) this);
    }

    /** Only after the game has saved the world: until then nothing of ours may delay or break its way out. */
    @Inject(method = "stop", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/util/GlAllocationUtils;clear()V"))
    private void blackbox$stop(CallbackInfo ci) {
        Blackbox.shutdown();
    }

    @Inject(method = "gameCrashed", at = @At("HEAD"))
    private void blackbox$crash(CrashReport report, CallbackInfo ci) {
        Blackbox.crashed(report);
    }

    @WrapMethod(method = "handleMouseClick")
    private void blackbox$click(int button, Operation<Void> original) {
        int mark = Inputs.click(button);
        try {
            original.call(button);
        } finally {
            Causes.leave(mark);
        }
    }

    @WrapMethod(method = "respawnPlayer")
    private void blackbox$respawn(boolean worldSpawn, int dimension, Operation<Void> original) {
        String outer = Movement.relocate("respawn");
        try {
            original.call(worldSpawn, dimension);
        } finally {
            Movement.relocated(outer);
        }
    }

    @WrapMethod(method = "changeDimension")
    private void blackbox$portal(Operation<Void> original) {
        String outer = Movement.relocate("portal");
        try {
            original.call();
        } finally {
            Movement.relocated(outer);
        }
    }
}
