package blackbox.mod.mixin;

import net.minecraft.entity.projectile.ArrowEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(ArrowEntity.class)
public interface ArrowEntityAccess {
    @Accessor("inGround") boolean blackbox$inGround();

    @Accessor("blockX") int blackbox$blockX();

    @Accessor("blockY") int blackbox$blockY();

    @Accessor("blockZ") int blackbox$blockZ();
}
