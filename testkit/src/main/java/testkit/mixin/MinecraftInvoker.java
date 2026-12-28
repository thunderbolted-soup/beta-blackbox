package testkit.mixin;

import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;
import org.spongepowered.asm.mixin.gen.Invoker;

@Mixin(Minecraft.class)
public interface MinecraftInvoker {
    @Invoker("handleMouseClick") void testkit$click(int button);

    @Accessor("fullscreen") void testkit$fullscreen(boolean on);

    @Invoker("resize") void testkit$resize(int width, int height);
}
