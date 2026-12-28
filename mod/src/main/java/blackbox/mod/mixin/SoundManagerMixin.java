package blackbox.mod.mixin;

import blackbox.mod.Sounds;
import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import net.minecraft.client.sound.SoundManager;
import org.spongepowered.asm.mixin.Mixin;

@Mixin(SoundManager.class)
abstract class SoundManagerMixin {
    @WrapMethod(method = "playSound(Ljava/lang/String;FFFFF)V")
    private void blackbox$placed(String id, float x, float y, float z, float volume, float pitch, Operation<Void> original) {
        Object asked = Sounds.asked();
        original.call(id, x, y, z, volume, pitch);
        Sounds.answered(asked, id, x, y, z, volume, pitch, true);
    }

    @WrapMethod(method = "playSound(Ljava/lang/String;FF)V")
    private void blackbox$plain(String id, float volume, float pitch, Operation<Void> original) {
        Object asked = Sounds.asked();
        original.call(id, volume, pitch);
        Sounds.answered(asked, id, 0, 0, 0, volume, pitch, false);
    }

    @WrapMethod(method = "playStreaming")
    private void blackbox$record(String id, float x, float y, float z, float volume, float pitch, Operation<Void> original) {
        Object asked = Sounds.asked();
        original.call(id, x, y, z, volume, pitch);
        Sounds.answeredStream(asked);
    }
}
