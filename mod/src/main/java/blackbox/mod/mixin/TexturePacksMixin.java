package blackbox.mod.mixin;

import blackbox.mod.Effects;
import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import net.minecraft.client.resource.pack.TexturePack;
import net.minecraft.client.resource.pack.TexturePacks;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;

@Mixin(TexturePacks.class)
abstract class TexturePacksMixin {
    @Shadow public TexturePack selected;

    @WrapMethod(method = "select")
    private boolean blackbox$select(TexturePack pack, Operation<Boolean> original) {
        TexturePack before = this.selected;
        boolean changed = original.call(pack);
        Effects.pack(before, this.selected);
        return changed;
    }
}
