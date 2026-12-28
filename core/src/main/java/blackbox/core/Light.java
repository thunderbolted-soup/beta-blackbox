package blackbox.core;

import java.util.Arrays;
import java.util.function.Function;

/**
 * The light of one chunk as it was, with the mistakes that were in it: by section and kind 2048 bytes as the game holds
 * them, or one number for all of it. Never changes: a new record makes a new one, so states can share it. In a record a
 * half is a number, a part of a body, or only what is different from what it was: docs/adr/0018.
 */
final class Light {
    /** Who: bits, for more than one can have written since the last look. The order is part of the format. */
    static final String[] BY = {"game", "shineko", "other_thread", "loaded", "unseen", "base"};
    static final int LOADED = 8, UNSEEN = 16, BASE = 32;
    static final int BYTES = 2048;

    /**
     * What stands behind the slot in a record: up to 15 every place has this light; the only half in a body, before format 8;
     * not known; what is different from what it was; the first half in a body, which is named; the next one in it.
     */
    private static final int ALONE = 16, UNKNOWN = 17, DIFFERENT = 18, FIRST = 19, NEXT = 20;

    /** Half a section. What it is does not change, but how that is known does: differences are put together when somebody asks. */
    static final class Part {
        private static final byte[] LOST = {};
        private static final Part NOT_KNOWN = new Part(null, 0, -1);
        private static final Part[] EVEN = new Part[16];

        static {
            for (int i = 0; i < 16; i++) EVEN[i] = new Part(null, 0, i);
        }

        /** Which half of the body it is, when it is in one. */
        private final Body body;
        private final int index;
        /** The number that every place has, or -1. */
        final int all;
        /** Or else: what it was before, and what is different. */
        private volatile Part before;
        private byte[] difference;
        private volatile byte[] whole;

        private Part(Body body, int index, int all) {
            this.body = body;
            this.index = index;
            this.all = all;
        }

        static Part even(int light) {
            return EVEN[light];
        }

        /** The number that every place has, or -1. */
        static int even(byte[] data, int at) {
            byte first = data[at];
            if ((first & 15) != (first >> 4 & 15)) return -1;
            for (int i = at + 1; i < at + BYTES; i++) if (data[i] != first) return -1;
            return first & 15;
        }

        /** Whether both are the same light. What is known only by its differences is put together for that. */
        static boolean same(Part a, Part b) {
            if (a == b) return true;
            if (a == null || b == null) return false;
            if (a.all >= 0 || b.all >= 0) return a.all == b.all;
            if (a.body != null && b.body != null) return a.body == b.body && a.index == b.index;
            return Arrays.equals(a.bytes(), b.bytes());
        }

        /** Null when it is not known. It belongs to everybody and must not be written to. */
        byte[] bytes() {
            if (body != null) return !body.known() ? null : Arrays.copyOfRange(body.halves(), index * BYTES, (index + 1) * BYTES);
            if (all >= 0) {
                byte[] same = new byte[BYTES];
                Arrays.fill(same, (byte) (all << 4 | all));
                return same;
            }
            if (whole == null && before != null) putTogether();
            byte[] known = whole;
            return known == null || known == LOST ? null : known;
        }

        private void putTogether() {
            java.util.ArrayDeque<Part> later = new java.util.ArrayDeque<>();
            Part first = this;
            for (Part p; first.whole == null && (p = first.before) != null; first = p) later.push(first);
            byte[] now = first.bytes();
            if (now != null) now = now.clone();
            for (Part p : later) if (now != null && !apply(p.difference, now)) now = null;
            whole = now == null ? LOST : now;
            before = null; // only now, for somebody may look from another thread
        }

        private static boolean apply(byte[] difference, byte[] to) {
            Buf.In in = new Buf.In(difference, 0, difference.length);
            int check = in.u8() << 8 | in.u8();
            for (int at = 0; in.at < in.end; ) {
                at += in.varint();
                for (int n = in.varint(); n > 0; n--) to[at++] ^= in.u8();
            }
            return check == check(to, 0);
        }
    }

    private static int check(byte[] data, int at) {
        java.util.zip.CRC32 crc = new java.util.zip.CRC32();
        crc.update(data, at, BYTES);
        return (int) crc.getValue() & 0xFFFF;
    }

    private static final Part[] NONE = {};
    /** From the lowest slot on; null where there is no section, and the light is what the game takes it for then. */
    private final Part[] parts;
    private final int low;

    private Light(Part[] parts, int low) {
        this.parts = parts;
        this.low = low;
    }

    static final Light EMPTY = new Light(NONE, 0);

    /** What the game takes the light for where there is no section. */
    static int without(int slot, Integer dimension) {
        return (slot & 1) != 0 && (dimension == null || dimension != -1) ? 15 : 0;
    }

    /** @param kind 0 of blocks, 1 of the sky */
    static int slot(int y, int kind) {
        return y * 2 + kind;
    }

    Part part(int slot) {
        int i = slot - low;
        return i < 0 || i >= parts.length ? null : parts[i];
    }

    int low() {
        return low;
    }

    /** Behind the last one. */
    int high() {
        return low + parts.length;
    }

    static void begin(Buf b, long tick, int x, int z, int by) {
        b.begin(Format.LIGHT);
        b.i64(tick);
        b.i32(x);
        b.i32(z);
        b.u8(by);
    }

    static void even(Buf b, int slot, int light) {
        b.zigzag(slot);
        b.u8(light);
    }

    /**
     * Only what is different, when that is little. Whoever plays it can tell from the check whether it was the same before.
     *
     * @return false when it is too much, and nothing is written
     */
    static boolean different(Buf b, int slot, byte[] was, byte[] now, int at) {
        int start = b.size;
        b.zigzag(slot);
        b.u8(DIFFERENT);
        int length = b.size;
        b.size += 2;
        int check = check(now, at);
        b.u8(check >> 8);
        b.u8(check);
        for (int i = 0, from = 0; ; ) {
            while (i < BYTES && now[at + i] == was[i]) i++;
            if (i == BYTES) break;
            int first = i, last = i;
            for (; i < BYTES && i - last < 3; i++) if (now[at + i] != was[i]) last = i;
            i = last + 1;
            b.varint(first - from);
            b.varint(i - first);
            for (int n = first; n < i; n++) b.u8(now[at + n] ^ was[n]);
            from = i;
            if (b.size - length > ENOUGH) {
                b.size = start;
                return false;
            }
        }
        int size = b.size - length - 2;
        b.data[length] = (byte) (size >> 8);
        b.data[length + 1] = (byte) size;
        return true;
    }

    /** Half a section alone takes about 200 bytes, but it cannot be packed any further. */
    private static final int ENOUGH = 512;

    /** Slots that are the halves in this body, one after the other. */
    static void whole(Buf b, int[] slots, int count, Body.Print print) {
        for (int i = 0; i < count; i++) {
            b.zigzag(slots[i]);
            b.u8(i == 0 ? FIRST : NEXT);
            if (i > 0) continue;
            b.i64(print.a);
            b.i64(print.b);
        }
    }

    /** All of it that is not the same everywhere, or null. Worked out once; the light holds on to it instead of what it was made of. */
    Body whole() {
        if (settled) return whole;
        Buf raw = new Buf(parts.length * BYTES);
        for (Part p : parts) {
            byte[] bytes = p == null || p.all >= 0 ? null : p.bytes();
            if (bytes != null) raw.bytes(bytes, 0, BYTES);
        }
        if (raw.size > 0) {
            whole = Body.light(raw, Body.printOfLight(raw));
            for (int i = 0, n = 0; i < parts.length; i++) {
                Part p = parts[i];
                if (p != null && p.all < 0) parts[i] = p.bytes() == null ? Part.NOT_KNOWN : new Part(whole, n++, -1);
            }
        }
        settled = true;
        return whole;
    }

    private Body whole;
    private boolean settled;

    /** After {@link #whole}, whose body has to be there too. */
    void write(Buf b, long tick, int x, int z) {
        begin(b, tick, x, z, BASE);
        int[] slots = new int[parts.length];
        int count = 0;
        for (int i = 0; i < parts.length; i++) {
            Part p = parts[i];
            if (p == null) continue;
            if (p.body != null) slots[count++] = low + i;
            else even(b, low + i, p.all < 0 ? UNKNOWN : p.all);
        }
        if (count > 0) whole(b, slots, count, whole.print);
        b.end();
    }

    static String by(int bits) {
        StringBuilder s = new StringBuilder();
        for (int i = 0; i < BY.length; i++) if ((bits >> i & 1) != 0) s.append(s.length() == 0 ? "" : "+").append(BY[i]);
        return s.toString();
    }

    /** Every half in a record, from behind the bits of who on: its slot, and the body it is in or null. */
    interface Each {
        void at(int slot, Body.Print body);
    }

    static void read(Buf.In in, Each each) {
        Body.Print body = null;
        while (in.at < in.end) {
            int slot = (int) in.zigzag(), what = in.u8();
            if (what == ALONE || what == FIRST) body = new Body.Print(in.i64(), in.i64());
            else if (what == DIFFERENT) {
                int size = in.u8() << 8 | in.u8();
                in.at += size;
            }
            each.at(slot, what == ALONE || what == FIRST || what == NEXT ? body : null);
        }
    }

    /** From behind the place and the bits of who. */
    Light play(Buf.In in, Function<Body.Print, Body> bodies) {
        Part[] now = parts.clone();
        int low = this.low, index = 0;
        Body body = null;
        while (in.at < in.end) {
            int slot = (int) in.zigzag(), what = in.u8();
            if (now.length == 0) low = slot & ~15;
            int from = Math.min(low, slot & ~15), to = Math.max(low + now.length, (slot | 15) + 1);
            if (from < low || to > low + now.length) {
                Part[] more = new Part[to - from];
                System.arraycopy(now, 0, more, low - from, now.length);
                now = more;
                low = from;
            }
            Part part;
            if (what < ALONE) part = Part.even(what);
            else if (what == DIFFERENT) {
                int size = in.u8() << 8 | in.u8();
                Part before = now[slot - low];
                if (before == null || before == Part.NOT_KNOWN) part = Part.NOT_KNOWN;
                else {
                    part = new Part(null, 0, -1);
                    part.difference = Arrays.copyOfRange(in.data, in.at, in.at + size); // the array may be used again
                    part.before = before;
                }
                in.at += size;
            } else if (what == UNKNOWN) part = Part.NOT_KNOWN;
            else {
                if (what == NEXT) index++;
                else {
                    index = 0;
                    body = bodies.apply(new Body.Print(in.i64(), in.i64()));
                }
                part = body == null ? Part.NOT_KNOWN : new Part(body, index, -1); // better unknown than wrong
            }
            now[slot - low] = part;
        }
        return new Light(now, low);
    }
}
