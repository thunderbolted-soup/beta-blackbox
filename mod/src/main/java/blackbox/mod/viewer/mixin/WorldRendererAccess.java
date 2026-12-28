package blackbox.mod.viewer.mixin;

import net.minecraft.client.render.WorldRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(WorldRenderer.class)
public interface WorldRendererAccess {
    /** By which the clouds move. */
    @Accessor("ticks") void blackbox$ticks(int ticks);
}
