package blackbox.mod.viewer.mixin;

import net.minecraft.client.render.Frustum;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(Frustum.class)
public interface FrustumAccess {
    /** With the matrices of the last frame. */
    @Accessor("INSTANCE")
    static Frustum blackbox$last() {
        throw new AssertionError();
    }
}
