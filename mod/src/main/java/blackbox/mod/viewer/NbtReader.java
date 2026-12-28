package blackbox.mod.viewer;

import net.minecraft.nbt.*;

/** Reads what {@code NbtWords} has written: {Items:[{Count:3b,Slot:0b,stationapi:id:"minecraft:sand"}]}. */
final class NbtReader {
    private final String s;
    private int at;

    private NbtReader(String s) {
        this.s = s;
    }

    /** @throws IllegalArgumentException when it is something else */
    static NbtCompound read(String words) {
        NbtReader r = new NbtReader(words);
        try {
            if (r.value() instanceof NbtCompound c && r.at == words.length()) return c;
        } catch (IndexOutOfBoundsException | NumberFormatException e) {
            throw new IllegalArgumentException("not to be read at " + r.at + ": " + words, e);
        }
        throw new IllegalArgumentException("not to be read at " + r.at + ": " + words);
    }

    private NbtElement value() {
        char c = s.charAt(at);
        if (c == '{') return compound();
        if (c == '"') return new NbtString(string());
        if (s.startsWith("[B;", at)) return bytes();
        if (c == '[') return list();
        return number();
    }

    private NbtCompound compound() {
        NbtCompound all = new NbtCompound();
        at++;
        while (s.charAt(at) != '}') {
            if (s.charAt(at) == ',') at++;
            int from = at, to = s.indexOf(':', at);
            while (to >= 0 && !begins(s.charAt(to + 1))) to = s.indexOf(':', to + 1); // a name can have a colon in it too
            if (to < 0) throw new IndexOutOfBoundsException();
            at = to + 1;
            all.put(s.substring(from, to), value());
        }
        at++;
        return all;
    }

    private static boolean begins(char c) {
        return c == '{' || c == '[' || c == '"' || c == '-' || c >= '0' && c <= '9' || c == 'N' || c == 'I';
    }

    private NbtList list() {
        NbtList all = new NbtList();
        at++;
        while (s.charAt(at) != ']') {
            if (s.charAt(at) == ',') at++;
            all.add(value());
        }
        at++;
        return all;
    }

    private NbtByteArray bytes() {
        int to = s.indexOf(']', at);
        String all = s.substring(at + 3, to);
        String[] parts = all.isEmpty() ? new String[0] : all.split(",");
        byte[] bytes = new byte[parts.length];
        for (int i = 0; i < parts.length; i++) bytes[i] = Byte.parseByte(parts[i]);
        at = to + 1;
        return new NbtByteArray(bytes);
    }

    private String string() {
        StringBuilder all = new StringBuilder();
        for (at++; s.charAt(at) != '"'; at++) {
            if (s.charAt(at) == '\\') at++;
            all.append(s.charAt(at));
        }
        at++;
        return all.toString();
    }

    private NbtElement number() {
        int from = at;
        while (at < s.length() && ",]}".indexOf(s.charAt(at)) < 0) at++;
        String n = s.substring(from, at), all = n.substring(0, Math.max(0, n.length() - 1));
        switch (n.charAt(n.length() - 1)) {
            case 'b': return new NbtByte(Byte.parseByte(all));
            case 's': return new NbtShort(Short.parseShort(all));
            case 'L': return new NbtLong(Long.parseLong(all));
            case 'f': return new NbtFloat(Float.parseFloat(all));
            case 'd': return new NbtDouble(Double.parseDouble(all));
            default: return new NbtInt(Integer.parseInt(n));
        }
    }
}
