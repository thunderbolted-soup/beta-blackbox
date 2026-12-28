package blackbox.mod.mixin;

import blackbox.mod.Inputs;
import blackbox.mod.Screens;
import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import net.minecraft.entity.player.ClientPlayerEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ClientPlayerEntity.class)
abstract class ClientPlayerEntityMixin {
    @Inject(method = "updateKey", at = @At("HEAD"))
    private void blackbox$key(int key, boolean down, CallbackInfo ci) {
        Inputs.updated(key, down);
    }

    @Inject(method = "releaseAllKeys", at = @At("HEAD"))
    private void blackbox$released(CallbackInfo ci) {
        Inputs.released();
    }

    @Inject(method = "tickMovement", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/input/Input;update(Lnet/minecraft/entity/player/PlayerEntity;)V", shift = At.Shift.AFTER))
    private void blackbox$walk(CallbackInfo ci) {
        Inputs.walked((ClientPlayerEntity) (Object) this);
    }

    @WrapMethod(method = "sendChatMessage")
    private void blackbox$say(String message, Operation<Void> original) {
        Screens.say(message, () -> original.call(message));
    }
}
