package blackbox.mod.viewer;

import net.minecraft.block.Block;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.modificationstation.stationapi.api.registry.BlockRegistry;
import net.modificationstation.stationapi.api.registry.ItemRegistry;
import net.modificationstation.stationapi.api.util.Identifier;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;

/** Reads the words in which {@code Looks} has written down items and blocks. What is not in this game becomes sponge, and is said on the screen. */
final class Stacks {
    private Stacks() {
    }

    /** "minecraft:wool:14*3". Null for "none" and for nothing. */
    static ItemStack read(String words, Set<String> missing) {
        if (words == null || words.equals("none")) return null;
        int star = words.lastIndexOf('*'), count = star < 0 ? 1 : number(words.substring(star + 1), 1);
        String name = star < 0 ? words : words.substring(0, star);
        int damage = 0, colon = name.lastIndexOf(':');
        if (colon > 0 && (name.indexOf(':') < colon || name.startsWith("?")) && name.substring(colon + 1).matches("-?\\d+")) {
            damage = number(name.substring(colon + 1), 0);
            name = name.substring(0, colon);
        }
        Item item = item(name);
        if (item == null) {
            missing.add(name);
            return new ItemStack(Block.SPONGE, count);
        }
        return new ItemStack(item.id, count, damage);
    }

    private static Item item(String name) {
        try {
            if (name.startsWith("?")) return Item.ITEMS[number(name.substring(1), 0)];
            Item item = ItemRegistry.INSTANCE.get(Identifier.of(name));
            return item != null && name.equals(String.valueOf(ItemRegistry.INSTANCE.getId(item))) ? item : null;
        } catch (RuntimeException e) { // no such name can be
            return null;
        }
    }

    static int block(String name, Set<String> missing) {
        try {
            Block block = name.startsWith("?") ? Block.BLOCKS[number(name.substring(1), 0)] : BlockRegistry.INSTANCE.get(Identifier.of(name));
            if (block != null && (name.startsWith("?") || name.equals(String.valueOf(BlockRegistry.INSTANCE.getId(block))))) return block.id;
        } catch (RuntimeException e) {
            // as below
        }
        missing.add(name);
        return Block.SPONGE.id;
    }

    /** "size=4 sheared" by name, with "" where there is no value. */
    static Map<String, String> words(String look) {
        Map<String, String> all = new LinkedHashMap<>();
        if (look == null) return all;
        for (String word : look.split(" ")) {
            int is = word.indexOf('=');
            if (is < 0) all.put(word, "");
            else all.put(word.substring(0, is), word.substring(is + 1));
        }
        return all;
    }

    static int number(String s, int otherwise) {
        try {
            return s == null ? otherwise : Integer.parseInt(s);
        } catch (NumberFormatException e) {
            return otherwise;
        }
    }
}
