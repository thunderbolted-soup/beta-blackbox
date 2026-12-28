package blackbox.mod.mixin;

import net.minecraft.entity.projectile.thrown.SnowballEntity;
import net.minecraft.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(SnowballEntity.class)
public interface SnowballEntityAccess {
    @Accessor("owner") LivingEntity blackbox$owner();
}
