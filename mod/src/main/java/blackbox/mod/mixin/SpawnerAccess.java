package blackbox.mod.mixin;

import net.minecraft.world.NaturalSpawner;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

import java.util.Set;

@Mixin(NaturalSpawner.class)
public interface SpawnerAccess {
    @Accessor("mobSpawningChunks") static Set<?> blackbox$chunks() {
        throw new AssertionError();
    }
}
