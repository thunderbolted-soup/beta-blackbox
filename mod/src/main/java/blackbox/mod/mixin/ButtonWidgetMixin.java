package blackbox.mod.mixin;

import blackbox.mod.Screens;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.widget.ButtonWidget;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(ButtonWidget.class)
abstract class ButtonWidgetMixin {
    @Inject(method = "isMouseOver", at = @At("RETURN"))
    private void blackbox$hit(Minecraft minecraft, int mouseX, int mouseY, CallbackInfoReturnable<Boolean> cir) {
        if (cir.getReturnValueZ()) Screens.hit((ButtonWidget) (Object) this);
    }
}
