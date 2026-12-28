package blackbox.mod.mixin;

import blackbox.mod.Sounds;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import paulscode.sound.SoundSystemLogger;

/** Runs on the threads of the sound system. */
@Mixin(value = SoundSystemLogger.class, remap = false)
abstract class SoundSystemLoggerMixin {
    @Inject(method = "errorMessage", at = @At("HEAD"))
    private void blackbox$error(String where, String what, int indent, CallbackInfo ci) {
        Sounds.complained(where, what);
    }

    @Inject(method = "printExceptionMessage", at = @At("HEAD"))
    private void blackbox$exception(Exception e, int indent, CallbackInfo ci) {
        Sounds.complained("exception", String.valueOf(e));
    }
}
