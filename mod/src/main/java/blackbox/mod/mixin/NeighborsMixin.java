package blackbox.mod.mixin;

import blackbox.mod.BlockChanges;
import net.minecraft.world.World;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Who is told that a block has changed, and what they do then. Thousands of times a tick: nothing may be allocated. */
@Mixin(value = World.class, priority = 1500)
abstract class NeighborsMixin {
    @Inject(method = "notifyNeighbors", at = @At("HEAD"))
    private void blackbox$tells(int x, int y, int z, int id, CallbackInfo ci) {
        BlockChanges.tells((World) (Object) this, x, y, z, id);
    }

    @Inject(method = "notifyNeighbors", at = @At("RETURN"))
    private void blackbox$told(int x, int y, int z, int id, CallbackInfo ci) {
        BlockChanges.toldAll();
    }
}
