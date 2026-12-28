package testkit.mixin;

import net.minecraft.client.gui.screen.ingame.HandledScreen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;
import org.spongepowered.asm.mixin.gen.Invoker;

@Mixin(HandledScreen.class)
public interface HandledScreenInvoker {
    @Invoker("mouseClicked") void testkit$click(int x, int y, int button);

    @Invoker("mouseReleased") void testkit$release(int x, int y, int button);

    @Accessor("backgroundWidth") int testkit$width();

    @Accessor("backgroundHeight") int testkit$height();
}
