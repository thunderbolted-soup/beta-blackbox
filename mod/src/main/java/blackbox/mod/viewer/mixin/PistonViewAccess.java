package blackbox.mod.viewer.mixin;

import net.minecraft.block.entity.PistonBlockEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(PistonBlockEntity.class)
public interface PistonViewAccess {
    /** Where it was at the tick before, 0 to 1. */
    @Accessor("progress") void blackbox$before(float way);

    /** And at this one. */
    @Accessor("lastProgress") void blackbox$now(float way);

    @Accessor("source") void blackbox$source(boolean source);
}
