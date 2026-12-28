package blackbox.mod;

import blackbox.core.Fixed;
import net.minecraft.block.Block;
import net.minecraft.block.entity.BlockEntity;
import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityRegistry;
import net.minecraft.entity.LightningEntity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.entity.projectile.FireballEntity;
import net.minecraft.entity.projectile.FishingBobberEntity;
import net.minecraft.entity.projectile.thrown.EggEntity;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.item.MusicDiscItem;
import net.minecraft.world.World;

import java.util.IdentityHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.Map;

/** Names used in events. */
final class Who {
    private static final Map<Block, String> BLOCKS = new IdentityHashMap<>();

    private Who() {
    }

    static String entity(Entity e) {
        if (e == null) return "none";
        return kind(e) + "#" + e.id;
    }

    /** By class: the name is asked for with every event. */
    private static final Map<Class<?>, String> KINDS = new ConcurrentHashMap<>();

    static String kind(Entity e) {
        String known = KINDS.get(e.getClass());
        if (known != null) return known;
        String name = e instanceof PlayerEntity ? "player" : e instanceof EggEntity ? "egg" : e instanceof FishingBobberEntity ? "hook"
                : e instanceof LightningEntity ? "lightning" : e instanceof FireballEntity ? "fireball" : EntityRegistry.getId(e);
        name = (name == null ? e.getClass().getSimpleName() : name).toLowerCase(Locale.ROOT);
        KINDS.put(e.getClass(), name);
        return name;
    }

    /** Never loads a chunk. */
    static String block(World world, int x, int y, int z) {
        String at = "@(" + x + "," + y + "," + z + ")";
        if (!world.isPosLoaded(x, y, z)) return "unloaded" + at;
        return block(world.getBlockId(x, y, z)) + at;
    }

    static String block(int id) {
        Block block = Block.BLOCKS[id];
        return block == null ? "air" : name(block);
    }

    static String name(Block block) {
        return BLOCKS.computeIfAbsent(block, b -> b.getTranslationKey() == null ? "block" + b.id : plain(b.getTranslationKey()));
    }

    static String item(ItemStack stack) {
        if (stack == null) return "none";
        String name = plain(stack.getItem().getTranslationKey());
        return stack.count > 0 ? name + "*" + stack.count : name; // all of it has just been taken
    }

    /** With what {@link #item} leaves out: how worn it is, or which kind of wool, dye or map. */
    static String stack(ItemStack stack) {
        return stack == null ? "none" : stack(stack.itemId, stack.count, stack.getDamage());
    }

    static String stack(int id, int count, int damage) {
        Item item = id < 0 || id >= Item.ITEMS.length ? null : Item.ITEMS[id];
        if (item == null) return "unknown" + id + "*" + count;
        String name = plain(item.getTranslationKey()) + (item instanceof MusicDiscItem ? "_" + ((MusicDiscItem) item).sound : "");
        if (item.getMaxDamage() > 0) return name + "*" + count + (damage == 0 ? "" : "[" + damage + "/" + item.getMaxDamage() + "]");
        return name + (damage == 0 ? "" : ":" + damage) + "*" + count;
    }

    static String block(BlockEntity e) {
        return block(e.world, e.x, e.y, e.z);
    }

    static String at(double x, double y, double z) {
        StringBuilder s = new StringBuilder(32).append('(');
        Fixed.append(s, x, 3).append(',');
        Fixed.append(s, y, 3).append(',');
        return Fixed.append(s, z, 3).append(')').toString();
    }

    private static String plain(String key) {
        return key == null ? "unnamed" : key.substring(Math.max(key.indexOf('.'), key.indexOf(':')) + 1).replaceAll("\\s", "_");
    }

    /** The name of a block or an item by its number. */
    static String kind(int id) {
        if (id == 0) return "air";
        if (id > 0 && id < Block.BLOCKS.length && Block.BLOCKS[id] != null) return name(Block.BLOCKS[id]);
        Item item = id < 0 || id >= Item.ITEMS.length ? null : Item.ITEMS[id];
        return item == null ? "unknown" + id : plain(item.getTranslationKey()) + (item instanceof MusicDiscItem ? "_" + ((MusicDiscItem) item).sound : "");
    }
}
