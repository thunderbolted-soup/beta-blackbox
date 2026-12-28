package blackbox.mod.mixin;

import blackbox.mod.Effects;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.world.World;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(World.class)
abstract class WorldEffectsMixin {
    @Inject(method = "worldEvent(Lnet/minecraft/entity/player/PlayerEntity;IIIII)V", at = @At("HEAD"))
    private void blackbox$event(PlayerEntity player, int event, int x, int y, int z, int data, CallbackInfo ci) {
        Effects.worldEvent(player, event, x, y, z, data);
    }

    @Inject(method = "addParticle", at = @At("HEAD"))
    private void blackbox$particle(String particle, double x, double y, double z, double vx, double vy, double vz, CallbackInfo ci) {
        Effects.named(particle, x, y, z);
    }

    @Inject(method = "addParticle", at = @At("RETURN"))
    private void blackbox$particleDone(String particle, double x, double y, double z, double vx, double vy, double vz, CallbackInfo ci) {
        Effects.namedEnd();
    }
}
