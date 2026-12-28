package blackbox.mod.mixin;

import blackbox.mod.Screens;
import net.minecraft.client.gui.widget.TextFieldWidget;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(TextFieldWidget.class)
abstract class TextFieldWidgetMixin {
    @Shadow public boolean focused;

    @Inject(method = "render", at = @At("HEAD"))
    private void blackbox$typing(CallbackInfo ci) {
        if (this.focused) Screens.typing();
    }
}
