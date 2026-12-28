package blackbox.mod.viewer.mixin;

import net.minecraft.client.sound.SoundEntry;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

import java.util.List;

@Mixin(SoundEntry.class)
public interface SoundEntryAccess {
    @Accessor("loadedSounds") List<?> blackbox$all();
}
