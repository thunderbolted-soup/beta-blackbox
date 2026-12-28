package blackbox.mod.mixin;

import blackbox.mod.Sounds;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import paulscode.sound.SoundSystem;

import java.net.URL;

/** The library under SoundManager. Mods that go around the game end here too, with the volume they chose. */
@Mixin(value = SoundSystem.class, remap = false)
abstract class SoundSystemMixin {
    @Inject(method = {"newSource(ZLjava/lang/String;Ljava/net/URL;Ljava/lang/String;ZFFFIF)V", "newStreamingSource(ZLjava/lang/String;Ljava/net/URL;Ljava/lang/String;ZFFFIF)V"}, at = @At("HEAD"))
    private void blackbox$source(boolean priority, String name, URL url, String file, boolean loop, float x, float y, float z, int fading, float reach, CallbackInfo ci) {
        Sounds.source(name, file);
    }

    @Inject(method = "setVolume", at = @At("HEAD"))
    private void blackbox$gain(String name, float gain, CallbackInfo ci) {
        Sounds.gain(name, gain);
    }

    @Inject(method = "play", at = @At("HEAD"))
    private void blackbox$play(String name, CallbackInfo ci) {
        Sounds.play(name);
    }

    @Inject(method = "stop", at = @At("HEAD"))
    private void blackbox$stop(String name, CallbackInfo ci) {
        Sounds.stop(name);
    }

    @Inject(method = "backgroundMusic(Ljava/lang/String;Ljava/net/URL;Ljava/lang/String;Z)V", at = @At("HEAD"))
    private void blackbox$music(String name, URL url, String file, boolean loop, CallbackInfo ci) {
        Sounds.music(name, file);
    }
}
