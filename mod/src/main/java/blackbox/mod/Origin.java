package blackbox.mod;

import net.fabricmc.loader.api.FabricLoader;
import net.fabricmc.loader.api.ModContainer;
import net.minecraft.block.Block;
import net.minecraft.block.DispenserBlock;
import net.minecraft.block.entity.BlockEntity;
import net.minecraft.block.entity.MobSpawnerBlockEntity;
import net.minecraft.client.Minecraft;
import net.minecraft.entity.Entity;
import net.minecraft.entity.FallingBlockEntity;
import net.minecraft.entity.ItemEntity;
import net.minecraft.entity.LightningEntity;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.TntEntity;
import net.minecraft.entity.mob.SlimeEntity;
import net.minecraft.entity.passive.ChickenEntity;
import net.minecraft.entity.passive.PigEntity;
import net.minecraft.entity.passive.SheepEntity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.entity.projectile.FishingBobberEntity;
import net.minecraft.entity.projectile.thrown.EggEntity;
import net.minecraft.item.Item;
import net.minecraft.world.NaturalSpawner;
import net.minecraft.world.World;

import java.util.Map;
import java.util.WeakHashMap;

/**
 * Who asked for it, by the stack: the nearest class that is not the world, the common part of entities or a tool of
 * Mixin. One look costs a few microseconds, so it is for things that happen rarely, like a spawn.
 */
final class Origin {
    private static final StackWalker WALKER = StackWalker.getInstance(StackWalker.Option.RETAIN_CLASS_REFERENCE);
    private static final Map<Class<?>, String> MODS = new WeakHashMap<>();

    private Origin() {
    }

    /** Null when there is nobody but the game's own loop. */
    static Class<?> asker() {
        return asker(null);
    }

    /** The same past the methods of this entity itself. */
    static Class<?> asker(Entity self) {
        return WALKER.walk(s -> s.map(StackWalker.StackFrame::getDeclaringClass).filter(c -> telling(c) && !c.isInstance(self)).findFirst().orElse(null));
    }

    private static boolean telling(Class<?> c) {
        if (World.class.isAssignableFrom(c) || c == Entity.class || c == Minecraft.class) return false;
        String name = c.getName();
        return !name.startsWith("blackbox.") && !name.startsWith("java.") && !name.startsWith("jdk.") && !name.startsWith("com.llamalad7.")
                && !name.startsWith("org.spongepowered.") && !name.startsWith("net.fabricmc.");
    }

    private static boolean is(Class<?> c, Class<?> kind) {
        return kind.isAssignableFrom(c);
    }

    /** The mod whose class it is, or null for the game's own. */
    static String mod(Class<?> c) {
        if (c == null || c.getName().startsWith("net.minecraft.")) return null;
        return MODS.computeIfAbsent(c, k -> {
            String file = k.getName().replace('.', '/') + ".class";
            for (ModContainer mod : FabricLoader.getInstance().getAllMods()) if (mod.findPath(file).isPresent()) return mod.getMetadata().getId();
            return "unknown";
        });
    }

    /** Why this entity came into the world. The class of a mod that extends the game's says as much as the game's own. */
    static String spawn(Entity e, Class<?> by) {
        if (e instanceof PlayerEntity) return "player";
        if (by == null) return e instanceof LightningEntity ? "weather" : "unknown";
        boolean item = e instanceof ItemEntity;
        if (is(by, NaturalSpawner.class)) return "natural";
        if (is(by, MobSpawnerBlockEntity.class)) return "spawner";
        if (is(by, Item.class)) return "player_item";
        if (is(by, DispenserBlock.class)) return "dispenser";
        if (is(by, Block.class)) return e instanceof FallingBlockEntity ? "fell" : e instanceof TntEntity ? "lit" : "block_drop";
        if (is(by, BlockEntity.class)) return "block_drop";
        if (is(by, SlimeEntity.class) && e instanceof SlimeEntity) return "split";
        if (is(by, PigEntity.class) && !item) return "converted";
        if (is(by, EggEntity.class)) return "hatched";
        if (is(by, FishingBobberEntity.class)) return "fished";
        if (item && is(by, PlayerEntity.class)) return Blackbox.game().player != null && Blackbox.game().player.health <= 0 ? "player_died" : "thrown";
        if (item && is(by, LivingEntity.class)) {
            if (Damage.victim() != null && Damage.victim().health <= 0) return "loot";
            return is(by, ChickenEntity.class) ? "laid" : is(by, SheepEntity.class) ? "wool" : "dropped";
        }
        if (is(by, FallingBlockEntity.class)) return "fell_apart";
        if (item && is(by, Entity.class)) return "broken"; // a boat, a minecart, a painting
        return mod(by) != null ? "mod" : "unknown";
    }
}
