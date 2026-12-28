package blackbox.mod.mixin;

import blackbox.mod.Inventories;
import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.screen.ingame.HandledScreen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;

/** Only screens with cells matter: mods move things in them without clicking. */
@Mixin(Screen.class)
abstract class ScreenCellsMixin {
    @WrapMethod(method = "onMouseEvent")
    private void blackbox$mouse(Operation<Void> original) {
        this.blackbox$input(original);
    }

    @WrapMethod(method = "onKeyboardEvent")
    private void blackbox$keyboard(Operation<Void> original) {
        this.blackbox$input(original);
    }

    @Unique
    private void blackbox$input(Operation<Void> original) {
        if (!((Object) this instanceof HandledScreen)) {
            original.call();
            return;
        }
        Inventories.screenInput(true);
        try {
            original.call();
        } finally {
            Inventories.screenInput(false);
        }
    }
}
