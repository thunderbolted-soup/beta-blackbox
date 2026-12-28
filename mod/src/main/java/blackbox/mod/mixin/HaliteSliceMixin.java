package blackbox.mod.mixin;

import blackbox.mod.Renders;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** The blocks and the light that a section is built from. The copy is made on the game thread, the look at it is not. */
@Pseudo
@Mixin(targets = "io.github.vinterus.halite.client.render.chunk.compile.WorldSlice", remap = false)
abstract class HaliteSliceMixin {
    @Shadow @Final static int SIZE;
    @Shadow @Final static int MARGIN;
    @Shadow @Final private int originX;
    @Shadow @Final private int originY;
    @Shadow @Final private int originZ;
    @Shadow @Final private int[] ids;
    @Shadow @Final private byte[] metas;
    @Shadow @Final private byte[] light;
    @Unique private long blackbox$tick;

    @Inject(method = "<init>", at = @At("RETURN"))
    private void blackbox$copied(CallbackInfo ci) {
        this.blackbox$tick = Renders.tick();
    }

    @Inject(method = "prepare", at = @At("HEAD"))
    private void blackbox$seen(CallbackInfo ci) {
        if (Renders.wanted()) Renders.seen(this.originX + MARGIN >> 4, this.originY + MARGIN >> 4, this.originZ + MARGIN >> 4, this.ids, this.metas, this.light, SIZE, MARGIN, this.blackbox$tick);
    }
}
