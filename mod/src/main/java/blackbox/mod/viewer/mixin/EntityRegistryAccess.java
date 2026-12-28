package blackbox.mod.viewer.mixin;

import net.minecraft.entity.EntityRegistry;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

import java.util.Map;

@Mixin(EntityRegistry.class)
public interface EntityRegistryAccess {
    /** Class by name. */
    @Accessor("idToClass")
    static Map<?, ?> blackbox$classes() {
        throw new AssertionError();
    }
}
