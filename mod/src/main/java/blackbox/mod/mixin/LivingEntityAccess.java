package blackbox.mod.mixin;

import net.minecraft.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(LivingEntity.class)
public interface LivingEntityAccess {
    @Accessor("jumping") boolean blackbox$jumping();

    /** The damage the short immunity after a hit was given for. */
    @Accessor("prevHealth") int blackbox$lastDamage();
}
