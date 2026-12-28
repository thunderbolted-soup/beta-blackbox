package blackbox.mod;

import net.minecraft.nbt.*;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * What the game would save, in words that can be read back: {Items:[{Count:3b,Slot:0b,id:4s}]}. The letter behind a number
 * is its kind: b, s, none for int, L, f, d. Names of people and folders are taken out of texts.
 */
final class NbtWords {
    private NbtWords() {
    }

    static String of(NbtCompound nbt, Collection<String> without) {
        StringBuilder s = new StringBuilder();
        compound(s, nbt, without);
        return s.toString();
    }

    private static void compound(StringBuilder s, NbtCompound nbt, Collection<String> without) {
        List<NbtElement> all = new ArrayList<>();
        for (Object e : nbt.values()) if (!without.contains(((NbtElement) e).getKey())) all.add((NbtElement) e);
        all.sort(java.util.Comparator.comparing(NbtElement::getKey)); // the game keeps them in no order
        s.append('{');
        for (int i = 0; i < all.size(); i++) {
            s.append(i == 0 ? "" : ",").append(key(all.get(i).getKey())).append(':');
            if (key(all.get(i).getKey()).equals("hidden")) s.append("\"hidden\""); // the key speaks of a password
            else element(s, all.get(i));
        }
        s.append('}');
    }

    private static final Map<String, String> KEYS = new HashMap<>();

    /** A mod may keep things under the name of a player. There are few keys, and they come back all the time. */
    private static String key(String key) {
        if (KEYS.size() > 4096) KEYS.clear();
        return KEYS.computeIfAbsent(key, Personal::clean);
    }

    private static void element(StringBuilder s, NbtElement e) {
        if (e instanceof NbtCompound) compound(s, (NbtCompound) e, List.of());
        else if (e instanceof NbtList) {
            NbtList list = (NbtList) e;
            s.append('[');
            for (int i = 0; i < list.size(); i++) {
                if (i > 0) s.append(',');
                element(s, list.get(i));
            }
            s.append(']');
        } else if (e instanceof NbtByte) s.append(((NbtByte) e).value).append('b');
        else if (e instanceof NbtShort) s.append(((NbtShort) e).value).append('s');
        else if (e instanceof NbtInt) s.append(((NbtInt) e).value);
        else if (e instanceof NbtLong) s.append(((NbtLong) e).value).append('L');
        else if (e instanceof NbtFloat) s.append(((NbtFloat) e).value).append('f');
        else if (e instanceof NbtDouble) s.append(((NbtDouble) e).value).append('d');
        else if (e instanceof NbtByteArray) {
            s.append("[B;");
            byte[] bytes = ((NbtByteArray) e).value;
            for (int i = 0; i < bytes.length; i++) s.append(i == 0 ? "" : ",").append(bytes[i]);
            s.append(']');
        } else if (e instanceof NbtString) {
            String v = ((NbtString) e).value;
            s.append('"').append((v.isEmpty() ? v : Personal.clean(v)).replace("\\", "\\\\").replace("\"", "\\\"")).append('"');
        } else s.append('"').append(e.toString().replace('"', '\'')).append('"'); // a kind that a mod has added
    }
}
