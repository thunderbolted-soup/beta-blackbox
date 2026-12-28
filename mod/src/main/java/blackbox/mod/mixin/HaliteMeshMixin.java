package blackbox.mod.mixin;

import blackbox.mod.Renders;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Coerce;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** How much there is to draw. */
@Pseudo
@Mixin(targets = "io.github.vinterus.halite.client.render.chunk.ChunkMesh", remap = false)
abstract class HaliteMeshMixin {
    @Shadow @Final private int quadCount;

    @Inject(method = "<init>", at = @At("RETURN"))
    private void blackbox$made(@Coerce Object mesh, @Coerce Object regions, @Coerce Object region, int pass, @Coerce Object section, CallbackInfo ci) {
        Renders.mesh(this.quadCount, mesh, section);
    }
}
