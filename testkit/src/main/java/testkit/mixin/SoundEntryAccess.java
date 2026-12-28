package testkit.mixin;

import net.minecraft.client.sound.SoundEntry;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

import java.util.Random;

@Mixin(SoundEntry.class)
public interface SoundEntryAccess {
    @Accessor("random") Random testkit$random();
}
