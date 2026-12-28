package blackbox.mod.mixin;

import blackbox.mod.Statistics;
import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import net.minecraft.entity.player.ClientPlayerEntity;
import net.minecraft.stat.Stat;
import org.spongepowered.asm.mixin.Mixin;

@Mixin(ClientPlayerEntity.class)
abstract class IncreaseStatMixin {
    @WrapMethod(method = "increaseStat")
    private void blackbox$asked(Stat stat, int amount, Operation<Void> original) {
        Statistics.asked(stat, () -> original.call(stat, amount));
    }
}
