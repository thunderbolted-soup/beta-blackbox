package blackbox.mod.mixin;

import blackbox.mod.Screens;
import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import net.minecraft.client.gui.hud.InGameHud;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(InGameHud.class)
abstract class MessagesMixin {
    @WrapMethod(method = "addChatMessage")
    private void blackbox$message(String message, Operation<Void> original) {
        Screens.message(message, () -> original.call(message));
    }

    @Inject(method = "setRecordPlayingOverlay", at = @At("HEAD"))
    private void blackbox$overlay(String record, CallbackInfo ci) {
        Screens.overlay(record);
    }
}
