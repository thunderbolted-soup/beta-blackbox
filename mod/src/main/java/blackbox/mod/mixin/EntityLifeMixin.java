package blackbox.mod.mixin;

import blackbox.mod.Life;
import blackbox.mod.Spawns;
import net.minecraft.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Entity.class)
abstract class EntityLifeMixin implements Life.Owner {
    @Unique private Life blackbox$life;

    @Override
    public Life blackbox$life() {
        if (this.blackbox$life == null) this.blackbox$life = new Life();
        return this.blackbox$life;
    }

    @Inject(method = "markDead", at = @At("HEAD"))
    private void blackbox$dying(CallbackInfo ci) {
        Spawns.dying((Entity) (Object) this);
    }
}
