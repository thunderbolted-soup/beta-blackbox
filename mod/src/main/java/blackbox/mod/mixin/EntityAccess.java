package blackbox.mod.mixin;

import net.minecraft.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(Entity.class)
public interface EntityAccess {
    @Accessor("fallDistance") float blackbox$fallDistance();

    @Accessor("submergedInWater") boolean blackbox$inWater();
}
