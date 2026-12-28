package blackbox.mod.mixin;

import net.minecraft.world.World;
import net.minecraft.world.storage.WorldStorage;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

import java.util.List;

@Mixin(World.class)
public interface WorldAccess {
    @Accessor("eventListeners") List blackbox$eventListeners();

    @Accessor("rainGradient") float blackbox$rain();

    @Accessor("thunderGradient") float blackbox$thunder();

    /** The method of the game that gives it is there on servers only. */
    @Accessor("storage") WorldStorage blackbox$storage();
}
