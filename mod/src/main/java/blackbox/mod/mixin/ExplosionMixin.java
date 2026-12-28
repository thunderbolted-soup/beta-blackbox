package blackbox.mod.mixin;

import blackbox.mod.BlockChanges;
import blackbox.mod.Causes;
import blackbox.mod.Explosions;
import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import net.minecraft.world.explosion.Explosion;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;

@Mixin(Explosion.class)
abstract class ExplosionMixin {
    @Unique private long blackbox$event;

    @WrapMethod(method = "explode")
    private void blackbox$explode(Operation<Void> original) {
        Object begun = Explosions.begin((Explosion) (Object) this);
        String outer = BlockChanges.acts("explosion"); // it can start fires
        try {
            original.call();
        } finally {
            BlockChanges.acted(outer);
            this.blackbox$event = Explosions.end(begun, (Explosion) (Object) this);
        }
    }

    /** Despite the name this is where the blocks break, and where a neighbouring TNT is lit. */
    @WrapMethod(method = "playExplosionSound")
    private void blackbox$breakBlocks(boolean addParticles, Operation<Void> original) {
        int mark = Causes.event(this.blackbox$event);
        String outer = BlockChanges.acts("explosion");
        try {
            original.call(addParticles);
        } finally {
            BlockChanges.acted(outer);
            Causes.leave(mark);
        }
    }
}
