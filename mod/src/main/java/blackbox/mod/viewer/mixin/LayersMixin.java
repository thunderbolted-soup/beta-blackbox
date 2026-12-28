package blackbox.mod.viewer.mixin;

import blackbox.mod.viewer.Viewer;
import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import net.minecraft.client.render.Culler;
import net.minecraft.client.render.WorldRenderer;
import net.minecraft.util.math.Vec3d;
import org.spongepowered.asm.mixin.Mixin;

/** After everybody has been drawn, and before the water. */
@Mixin(WorldRenderer.class)
abstract class LayersMixin {
    @WrapMethod(method = "renderEntities")
    private void blackbox$layers(Vec3d camera, Culler culler, float partial, Operation<Void> original) {
        original.call(camera, culler, partial);
        if (Viewer.on()) Viewer.layers();
    }
}
