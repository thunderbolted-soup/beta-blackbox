package blackbox.mod.mixin;

import net.minecraft.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(LivingEntity.class)
public interface LivingLifeAccess {
    /** Ticks without a player near or a hit. */
    @Accessor("despawnCounter") int blackbox$despawnCounter();
}
