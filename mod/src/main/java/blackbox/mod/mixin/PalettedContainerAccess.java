package blackbox.mod.mixin;

import net.modificationstation.stationapi.impl.world.chunk.PalettedContainer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(value = PalettedContainer.class, remap = false)
public interface PalettedContainerAccess {
    @Accessor("data") PalettedContainer.Data<?> blackbox$data();
}
