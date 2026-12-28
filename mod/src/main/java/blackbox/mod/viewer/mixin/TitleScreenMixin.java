package blackbox.mod.viewer.mixin;

import blackbox.mod.Words;
import blackbox.mod.viewer.RecordingsScreen;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.screen.TitleScreen;
import net.minecraft.client.gui.widget.ButtonWidget;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = TitleScreen.class, priority = 1500)
abstract class TitleScreenMixin extends Screen {
    @Unique private static final int blackbox$RECORDINGS = 17303;

    @Inject(method = "init", at = @At("RETURN"))
    @SuppressWarnings("unchecked")
    private void blackbox$button(CallbackInfo ci) {
        String text = Words.get("blackbox.recordings");
        int wide = textRenderer.getWidth(text) + 12;
        buttons.add(new ButtonWidget(blackbox$RECORDINGS, width - wide - 4, 4, wide, 20, text));
    }

    @Inject(method = "buttonClicked", at = @At("HEAD"))
    private void blackbox$open(ButtonWidget button, CallbackInfo ci) {
        if (button.id == blackbox$RECORDINGS) minecraft.setScreen(new RecordingsScreen(this));
    }
}
