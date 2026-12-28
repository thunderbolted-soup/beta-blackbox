package blackbox.mod.viewer.mixin;

import net.minecraft.client.render.GameRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(GameRenderer.class)
public interface GameRendererAccess {
    /** By which the rain falls. */
    @Accessor("ticks") void blackbox$ticks(int ticks);
}
