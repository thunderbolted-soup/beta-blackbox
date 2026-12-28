package blackbox.mod.mixin;

import blackbox.mod.Renders;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** The end of the work of another thread. */
@Pseudo
@Mixin(targets = "io.github.vinterus.halite.client.render.chunk.compile.ChunkBuildTask", remap = false)
abstract class HaliteTaskMixin {
    @Inject(method = "run", at = @At("RETURN"))
    private void blackbox$meshed(CallbackInfo ci) {
        Renders.meshed();
    }
}
