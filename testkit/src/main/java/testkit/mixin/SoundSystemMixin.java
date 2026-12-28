package testkit.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import paulscode.sound.CommandObject;
import paulscode.sound.SoundSystem;
import testkit.SoundScenarios;

/** Everything the game asks of the sound system goes through this queue. */
@Mixin(value = SoundSystem.class, remap = false)
abstract class SoundSystemMixin {
    @Inject(method = "CommandQueue", at = @At("HEAD"))
    private void testkit$asked(CommandObject command, CallbackInfoReturnable<Boolean> cir) {
        if (command != null) SoundScenarios.asked(command);
    }
}
