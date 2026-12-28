package blackbox.mod.viewer.mixin;

import blackbox.mod.viewer.Viewer;
import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyArg;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Minecraft.class)
abstract class MinecraftViewMixin {
    /** The game never pauses in the world of a server, and a recording looks like one. */
    @ModifyExpressionValue(method = "run", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/Minecraft;isWorldRemote()Z"))
    private boolean blackbox$pauses(boolean remote) {
        return remote && !Viewer.on();
    }

    @ModifyArg(method = "run", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/render/GameRenderer;onFrameUpdate(F)V"))
    private float blackbox$frame(float partial) {
        return Viewer.frame(partial);
    }

    /** While F3 is on the game draws its chart of frames over every screen. In the menu and in a recording it lies on the buttons, and nothing else of F3 is there. */
    @ModifyExpressionValue(method = "run", at = @At(value = "FIELD", target = "Lnet/minecraft/client/option/GameOptions;debugHud:Z", opcode = org.objectweb.asm.Opcodes.GETFIELD))
    private boolean blackbox$chart(boolean on) {
        return on && ((Minecraft) (Object) this).world != null && !Viewer.on();
    }

    /** The game listens where the player is. Who watches a recording hears it where the camera is. */
    @ModifyArg(method = "run", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/sound/SoundManager;updateListenerPosition(Lnet/minecraft/entity/LivingEntity;F)V"), index = 0)
    private net.minecraft.entity.LivingEntity blackbox$ear(net.minecraft.entity.LivingEntity player) {
        return Viewer.on() ? ((Minecraft) (Object) this).camera : player;
    }

    /** At every change of the world the game waits for all of the memory to be cleaned: half a second in the middle of a recording that goes to the Nether. */
    @com.llamalad7.mixinextras.injector.v2.WrapWithCondition(method = "setWorld(Lnet/minecraft/world/World;Ljava/lang/String;Lnet/minecraft/entity/player/PlayerEntity;)V", at = @At(value = "INVOKE", target = "Ljava/lang/System;gc()V"))
    private boolean blackbox$noCleaning() {
        return !Viewer.on();
    }

    @Inject(method = "tick", at = @At("RETURN"))
    private void blackbox$tick(CallbackInfo ci) {
        Viewer.tick();
    }
}
