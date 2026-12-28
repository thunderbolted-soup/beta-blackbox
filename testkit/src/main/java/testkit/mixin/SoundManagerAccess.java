package testkit.mixin;

import net.minecraft.client.sound.SoundEntry;
import net.minecraft.client.sound.SoundManager;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(SoundManager.class)
public interface SoundManagerAccess {
    @Accessor("sounds") SoundEntry testkit$sounds();

    @Accessor("timeUntilNextSong") void testkit$nextSong(int ticks);
}
