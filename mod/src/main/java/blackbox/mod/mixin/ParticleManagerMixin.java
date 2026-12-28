package blackbox.mod.mixin;

import blackbox.mod.Effects;
import net.minecraft.client.particle.Particle;
import net.minecraft.client.particle.ParticleManager;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ParticleManager.class)
abstract class ParticleManagerMixin {
    @Inject(method = "addParticle", at = @At("HEAD"))
    private void blackbox$added(Particle particle, CallbackInfo ci) {
        Effects.unnamed(particle);
    }

    @Inject(method = "addBlockBreakParticles", at = @At("HEAD"))
    private void blackbox$broken(int x, int y, int z, int id, int meta, CallbackInfo ci) {
        Effects.named("block_broken", x, y, z);
    }

    @Inject(method = "addBlockBreakParticles", at = @At("RETURN"))
    private void blackbox$brokenDone(int x, int y, int z, int id, int meta, CallbackInfo ci) {
        Effects.namedEnd();
    }

    @Inject(method = "addBlockBreakingParticles", at = @At("HEAD"))
    private void blackbox$breaking(int x, int y, int z, int side, CallbackInfo ci) {
        Effects.named("block_breaking", x, y, z);
    }

    @Inject(method = "addBlockBreakingParticles", at = @At("RETURN"))
    private void blackbox$breakingDone(int x, int y, int z, int side, CallbackInfo ci) {
        Effects.namedEnd();
    }
}
