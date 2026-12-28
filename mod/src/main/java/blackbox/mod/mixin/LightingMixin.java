package blackbox.mod.mixin;

import blackbox.mod.Renders;
import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import net.minecraft.world.World;
import org.spongepowered.asm.mixin.Mixin;

/** What is marked in here is marked because of the light. */
@Mixin(World.class)
abstract class LightingMixin {
    @WrapMethod(method = "doLightingUpdates")
    private boolean blackbox$lights(Operation<Boolean> original) {
        boolean outer = Renders.lights(true);
        try {
            return original.call();
        } finally {
            Renders.lights(outer);
        }
    }
}
