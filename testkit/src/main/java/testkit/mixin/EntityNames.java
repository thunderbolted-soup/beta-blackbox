package testkit.mixin;

import net.minecraft.entity.EntityRegistry;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

import java.util.Map;

@Mixin(EntityRegistry.class)
public interface EntityNames {
    @Accessor("idToClass")
    static Map<Object, Object> testkit$classes() {
        throw new AssertionError();
    }

    @Accessor("classToId")
    static Map<Object, Object> testkit$names() {
        throw new AssertionError();
    }
}
