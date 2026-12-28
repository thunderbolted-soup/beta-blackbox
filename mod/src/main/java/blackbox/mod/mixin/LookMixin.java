package blackbox.mod.mixin;

import blackbox.mod.Inputs;
import blackbox.mod.Window;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.client.Minecraft;
import net.minecraft.client.render.GameRenderer;
import net.minecraft.entity.player.ClientPlayerEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(GameRenderer.class)
abstract class LookMixin {
    @WrapOperation(method = "onFrameUpdate", at = @At(value = "INVOKE", target = "Lnet/minecraft/entity/player/ClientPlayerEntity;changeLookDirection(FF)V"))
    private void blackbox$turn(ClientPlayerEntity player, float dx, float dy, Operation<Void> original) {
        Inputs.turned(player, dx, dy, () -> original.call(player, dx, dy));
    }

    @WrapOperation(method = "onFrameUpdate", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/Minecraft;pauseGame()V"))
    private void blackbox$pause(Minecraft minecraft, Operation<Void> original) {
        Window.pause(() -> original.call(minecraft));
    }
}
