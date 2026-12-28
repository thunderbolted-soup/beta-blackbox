package blackbox.mod.mixin;

import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(Minecraft.class)
public interface MinecraftAccess {
    @Accessor("INSTANCE") static Minecraft blackbox$instance() {
        throw new AssertionError();
    }

    @Accessor("attackCooldown") int blackbox$attackCooldown();

    @Accessor("lastTickTime") long blackbox$lastTickTime();
}
