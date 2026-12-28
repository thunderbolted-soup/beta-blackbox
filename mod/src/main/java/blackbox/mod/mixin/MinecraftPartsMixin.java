package blackbox.mod.mixin;

import blackbox.mod.Machine;
import blackbox.mod.Machine.Part;
import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Marks for {@link Machine}: what the time from here on is spent for. */
@Mixin(Minecraft.class)
abstract class MinecraftPartsMixin {
    @Inject(method = "tick", at = @At("HEAD"))
    private void blackbox$tick(CallbackInfo ci) {
        Machine.tickBegins();
    }

    @Inject(method = "tick", at = @At("RETURN"))
    private void blackbox$ticked(CallbackInfo ci) {
        Machine.tickEnds();
    }

    @Inject(method = "tick", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/render/GameRenderer;updateCamera()V"))
    private void blackbox$camera(CallbackInfo ci) {
        Machine.lap(Part.CAMERA);
    }

    @Inject(method = "tick", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/World;tickEntities()V"))
    private void blackbox$entities(CallbackInfo ci) {
        Machine.lap(Part.ENTITIES);
    }

    @Inject(method = "tick", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/World;allowSpawning(ZZ)V"))
    private void blackbox$world(CallbackInfo ci) {
        Machine.lap(Part.WORLD);
    }

    @Inject(method = "tick", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/World;displayTick(III)V"))
    private void blackbox$effects(CallbackInfo ci) {
        Machine.lap(Part.EFFECTS);
    }

    @Inject(method = "tick", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/particle/ParticleManager;removeDeadParticles()V"))
    private void blackbox$particles(CallbackInfo ci) {
        Machine.lap(Part.PARTICLES);
    }

    @Inject(method = "run", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/sound/SoundManager;updateListenerPosition(Lnet/minecraft/entity/LivingEntity;F)V"))
    private void blackbox$sound(CallbackInfo ci) {
        Machine.lap(Part.SOUND);
    }

    @Inject(method = "run", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/World;doLightingUpdates()Z"))
    private void blackbox$light(CallbackInfo ci) {
        Machine.lap(Part.LIGHT);
    }

    @Inject(method = "run", at = @At(value = "INVOKE", target = "Lorg/lwjgl/opengl/Display;update()V", remap = false))
    private void blackbox$window(CallbackInfo ci) {
        Machine.probe("light");
        Machine.lap(Part.WINDOW);
    }

    @Inject(method = "run", at = @At(value = "INVOKE", target = "Lorg/lwjgl/opengl/Display;update()V", remap = false, shift = At.Shift.AFTER))
    private void blackbox$windowed(CallbackInfo ci) {
        Machine.probe("window");
        Machine.lap(Part.OTHER);
    }

    @Inject(method = "run", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/render/GameRenderer;onFrameUpdate(F)V"))
    private void blackbox$draw(CallbackInfo ci) {
        Machine.lap(Part.DRAW);
    }

    @Inject(method = "run", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/render/GameRenderer;onFrameUpdate(F)V", shift = At.Shift.AFTER))
    private void blackbox$drawn(CallbackInfo ci) {
        Machine.probe("draw");
        Machine.lap(Part.OTHER);
    }

    @Inject(method = "run", at = @At(value = "INVOKE", target = "Ljava/lang/Thread;sleep(J)V"))
    private void blackbox$sleep(CallbackInfo ci) {
        Machine.lap(Part.SLEEP);
    }

    @Inject(method = "run", at = @At(value = "INVOKE", target = "Ljava/lang/Thread;sleep(J)V", shift = At.Shift.AFTER))
    private void blackbox$slept(CallbackInfo ci) {
        Machine.lap(Part.OTHER);
    }

    @ModifyExpressionValue(method = "logGlError", at = @At(value = "INVOKE", target = "Lorg/lwjgl/opengl/GL11;glGetError()I", remap = false))
    private int blackbox$glError(int code, String phase) {
        Machine.glError(code, phase.replace(' ', '_').toLowerCase(java.util.Locale.ROOT));
        return code;
    }
}
