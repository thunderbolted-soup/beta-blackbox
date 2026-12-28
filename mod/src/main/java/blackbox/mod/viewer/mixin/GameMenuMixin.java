package blackbox.mod.viewer.mixin;

import blackbox.mod.Words;
import blackbox.mod.viewer.Again;
import net.minecraft.client.gui.screen.GameMenuScreen;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.widget.ButtonWidget;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** The way to the recordings from the menu of the pause: the world is saved and left as by the button for that, and entered again afterwards. */
@Mixin(value = GameMenuScreen.class, priority = 1500)
abstract class GameMenuMixin extends Screen {
    @Unique private static final int blackbox$RECORDINGS = 17303;

    @Inject(method = "init", at = @At("RETURN"))
    @SuppressWarnings("unchecked")
    private void blackbox$button(CallbackInfo ci) {
        if (!Again.can(minecraft)) return;
        String text = Words.get("blackbox.recordings");
        int wide = textRenderer.getWidth(text) + 12;
        buttons.add(new ButtonWidget(blackbox$RECORDINGS, width - wide - 4, 4, wide, 20, text));
    }

    @Inject(method = "buttonClicked", at = @At("HEAD"), cancellable = true)
    private void blackbox$open(ButtonWidget button, CallbackInfo ci) {
        if (button.id != blackbox$RECORDINGS) return;
        ci.cancel();
        Again.leave(minecraft);
    }
}
