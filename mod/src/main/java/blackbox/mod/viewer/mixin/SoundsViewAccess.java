package blackbox.mod.viewer.mixin;

import net.minecraft.client.sound.SoundEntry;
import net.minecraft.client.sound.SoundManager;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(SoundManager.class)
public interface SoundsViewAccess {
    @Accessor("sounds") SoundEntry blackbox$sounds();
}
