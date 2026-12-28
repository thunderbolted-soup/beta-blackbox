package blackbox.mod.mixin;

import net.minecraft.entity.projectile.thrown.EggEntity;
import net.minecraft.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(EggEntity.class)
public interface EggEntityAccess {
    @Accessor("owner") LivingEntity blackbox$owner();
}
