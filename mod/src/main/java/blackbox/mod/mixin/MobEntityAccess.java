package blackbox.mod.mixin;

import net.minecraft.entity.MobEntity;
import net.minecraft.entity.ai.pathing.Path;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(MobEntity.class)
public interface MobEntityAccess {
    @Accessor("path") Path blackbox$path();
}
