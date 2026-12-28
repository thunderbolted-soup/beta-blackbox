package blackbox.mod.mixin;

import blackbox.mod.DrawnSection;
import blackbox.mod.Renders;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** A section of the picture: asked for anew, built, gone. */
@Pseudo
@Mixin(targets = "io.github.vinterus.halite.client.render.chunk.RenderSection", remap = false)
abstract class HaliteSectionMixin implements DrawnSection {
    @Shadow @Final private int chunkX;
    @Shadow @Final private int chunkY;
    @Shadow @Final private int chunkZ;
    @Shadow private boolean dirty;
    @Shadow private boolean building;
    @Unique private State blackbox$state;

    @Override
    public State blackbox$state() {
        if (this.blackbox$state == null) this.blackbox$state = new State(this.chunkX, this.chunkY, this.chunkZ);
        return this.blackbox$state;
    }

    @Override
    public boolean blackbox$dirty() {
        return this.dirty;
    }

    @Override
    public boolean blackbox$building() {
        return this.building;
    }

    @Inject(method = "markDirty", at = @At("RETURN"))
    private void blackbox$marked(CallbackInfo ci) {
        Renders.dirty(this);
    }

    @Inject(method = "setBuilding", at = @At("RETURN"))
    private void blackbox$taken(boolean building, CallbackInfo ci) {
        if (building) Renders.taken(this);
    }

    @Inject(method = "setBuildResult", at = @At("RETURN"))
    private void blackbox$built(CallbackInfo ci) {
        Renders.built(this);
    }

    @Inject(method = "delete", at = @At("HEAD"))
    private void blackbox$gone(CallbackInfo ci) {
        Renders.gone(this);
    }
}
