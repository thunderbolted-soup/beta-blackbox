package blackbox.mod.viewer.mixin;

import net.minecraft.entity.mob.CreeperEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(CreeperEntity.class)
public interface CreeperViewAccess {
    @Accessor("fuseTime") void blackbox$fuse(int ticks);

    @Accessor("lastFuseTime") void blackbox$lastFuse(int ticks);
}
