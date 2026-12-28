package testkit.mixin;

import net.minecraft.entity.projectile.FishingBobberEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(FishingBobberEntity.class)
public interface FishingBobberAccess {
    @Accessor("hookCountdown") int testkit$countdown();

    @Accessor("hookCountdown") void testkit$countdown(int ticks);
}
