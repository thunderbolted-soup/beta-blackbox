package blackbox.mod.mixin;

import blackbox.mod.States;
import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import net.minecraft.entity.passive.SheepEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;

@Mixin(SheepEntity.class)
abstract class SheepEntityMixin {
    @Shadow public abstract boolean isSheared();

    @Shadow public abstract int getColor();

    @WrapMethod(method = "setSheared")
    private void blackbox$sheared(boolean sheared, Operation<Void> original) {
        boolean before = this.isSheared();
        original.call(sheared);
        if (before != this.isSheared()) States.became((SheepEntity) (Object) this, before ? "regrown" : "sheared");
    }

    @WrapMethod(method = "setColor")
    private void blackbox$color(int color, Operation<Void> original) {
        int before = this.getColor();
        original.call(color);
        if (before != this.getColor()) States.became((SheepEntity) (Object) this, "color", "was", before, "now", this.getColor());
    }
}
