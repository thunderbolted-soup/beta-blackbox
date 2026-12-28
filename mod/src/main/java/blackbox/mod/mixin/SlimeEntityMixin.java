package blackbox.mod.mixin;

import blackbox.mod.States;
import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import net.minecraft.entity.mob.SlimeEntity;
import org.spongepowered.asm.mixin.Mixin;

@Mixin(SlimeEntity.class)
abstract class SlimeEntityMixin {
    @WrapMethod(method = "markDead")
    private void blackbox$split(Operation<Void> original) {
        SlimeEntity self = (SlimeEntity) (Object) this;
        Object open = !self.dead && self.health <= 0 && self.getSize() > 1 ? States.makes(self, "split") : null;
        try {
            original.call();
        } finally {
            States.made(open);
        }
    }
}
