package blackbox.mod.mixin;

import net.minecraft.client.sound.SoundManager;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;
import paulscode.sound.SoundSystem;

@Mixin(SoundManager.class)
public interface SoundManagerAccess {
    @Accessor("soundSystem")
    static SoundSystem blackbox$soundSystem() {
        throw new AssertionError();
    }

    @Accessor("started")
    static boolean blackbox$started() {
        throw new AssertionError();
    }
}
