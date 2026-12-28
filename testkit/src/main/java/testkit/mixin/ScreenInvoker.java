package testkit.mixin;

import net.minecraft.client.gui.screen.Screen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

@Mixin(Screen.class)
public interface ScreenInvoker {
    @Invoker("mouseClicked") void testkit$click(int x, int y, int button);

    @Invoker("keyPressed") void testkit$key(char character, int key);
}
