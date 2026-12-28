package blackbox.mod.mixin;

import blackbox.mod.Options;
import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import net.minecraft.client.option.GameOptions;
import net.minecraft.client.option.Option;
import org.spongepowered.asm.mixin.Mixin;

@Mixin(GameOptions.class)
abstract class GameOptionsMixin {
    @WrapMethod(method = "setFloat")
    private void blackbox$slider(Option option, float value, Operation<Void> original) {
        Options.set((GameOptions) (Object) this, option, () -> original.call(option, value));
    }

    @WrapMethod(method = "setInt")
    private void blackbox$choice(Option option, int value, Operation<Void> original) {
        Options.set((GameOptions) (Object) this, option, () -> original.call(option, value));
    }
}
