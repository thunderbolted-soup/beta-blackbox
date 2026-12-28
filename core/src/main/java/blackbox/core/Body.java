package blackbox.core;

import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.List;
import java.util.zip.Deflater;
import java.util.zip.Inflater;

/** What a chunk is made of, or its light, compressed, under a fingerprint that is the same in every session. Never changes. */
class Body {
    static final class Print {
        final long a, b;

        Print(long a, long b) {
            this.a = a;
            this.b = b;
        }

        @Override
        public boolean equals(Object o) {
            return o instanceof Print && ((Print) o).a == a && ((Print) o).b == b;
        }

        @Override
        public int hashCode() {
            return (int) a;
        }
    }

    /**
     * How it is packed. DEFLATED: the only way there was before format 8. CELLS: {@link Cells}, chunks only, and the size is
     * not known. PLANES: halves of sections of light one behind the other, deflated layer by layer.
     */
    static final int DEFLATED = 0, CELLS = 1, PLANES = 2;

    /** Gives back what was left in the file. */
    interface Source {
        byte[] read(Place at);
    }

    /** Where in the file something is left: the part of the recording, the block in it, and the place in the unpacked block. */
    static final class Place {
        final Source source;
        final int part, block, at, length;

        Place(Source source, int part, int block, int at, int length) {
            this.source = source;
            this.part = part;
            this.block = block;
            this.at = at;
            this.length = length;
        }

        boolean same(Place p) {
            return part == p.part && block == p.block && at == p.at;
        }
    }

    /** A chunk as it was, and a record of what was found different in it, which stays in the file. */
    static final class Changed extends Body {
        private final Body was;
        private final int[] changes;
        private final int count;
        private final Place record;

        Changed(Body was, int[] changes, int count, Place record) {
            super(null);
            this.was = was;
            this.changes = count == 0 ? changes : java.util.Arrays.copyOf(changes, count * 2);
            this.count = count;
            this.record = record;
        }

        @Override
        void open(Blocks into) {
            was.open(into);
            for (int i = 0; i < count; i++) into.set(changes[i * 2], changes[i * 2 + 1]);
            byte[] bytes = record.source.read(record);
            Buf.In in = new Buf.In(bytes, 0, bytes.length);
            in.i64();
            BlockRows.read(Format.DIFFERENT, in, (x, y, z, cell, how, cause) -> into.set(Blocks.place(x, y, z), cell));
        }

        @Override
        boolean known() {
            return was.known();
        }

        /** The same record comes only once, so what was before it is the same too. */
        @Override
        boolean same(Body b) {
            return b == this || b instanceof Changed && record.same(((Changed) b).record);
        }
    }

    boolean same(Body b) {
        return b == this;
    }

    final Print print;
    int size, way;
    /** Null when it is left in the file, {@link Reel}, or is not there at all. */
    final byte[] packed;
    private Place place;
    /** Segments: where it is written, 0 when nowhere; the last one that speaks of it. The writer's own. */
    int writtenIn, lastUse;

    Body(Print print, int size, int way, byte[] packed) {
        this.print = print;
        this.way = way;
        this.size = size;
        this.packed = packed;
    }

    /** Somebody speaks of it; whether it is in the file is not known yet. */
    Body(Print print) {
        this(print, 0, 0, null);
    }

    void lies(int size, int way, Place place) {
        this.size = size;
        this.way = way;
        this.place = place;
    }

    boolean known() {
        return packed != null || place != null;
    }

    private byte[] bytes() {
        return packed != null ? packed : place.source.read(place);
    }

    static Body of(Blocks blocks, Print print) {
        return new Body(print, 0, CELLS, Cells.pack(blocks));
    }

    /** @param raw halves of sections of light as the game holds them */
    static Body light(Buf raw, Print print) {
        byte[] planes = planes(raw.data, raw.size, true);
        Deflater deflater = new Deflater(LEVEL, true);
        try {
            deflater.setInput(planes, 0, raw.size);
            deflater.finish();
            byte[] packed = new byte[raw.size + 64];
            int length = 0;
            while (!deflater.finished()) length += deflater.deflate(packed, length, packed.length - length);
            return new Body(print, raw.size, PLANES, java.util.Arrays.copyOf(packed, length));
        } finally {
            deflater.end();
        }
    }

    /** Level 6 is four hundredths smaller and takes half as long again. */
    private static final int LEVEL = 4;

    /** The game goes through x, then y, then z; light is much the same all over a layer, so here y goes first. */
    private static byte[] planes(byte[] from, int size, boolean there) {
        byte[] to = new byte[size];
        for (int half = 0; half < size; half += Light.BYTES) {
            for (int x = 0; x < 16; x++) {
                for (int y = 0; y < 16; y++) {
                    int game = half + (x << 7 | y << 3), plane = half + (y << 7 | x << 3);
                    System.arraycopy(from, there ? game : plane, to, there ? plane : game, 8);
                }
            }
        }
        return to;
    }

    void open(Blocks into) {
        if (way == CELLS) Cells.unpack(bytes(), into);
        else into.read(new Buf.In(raw(), 0, size));
    }

    private java.lang.ref.WeakReference<byte[]> opened;

    /** Of light. Whoever asks for one half asks for the others next. */
    byte[] halves() {
        java.lang.ref.WeakReference<byte[]> was = opened;
        byte[] raw = was == null ? null : was.get();
        if (raw == null) opened = new java.lang.ref.WeakReference<>(raw = raw());
        return raw;
    }

    private byte[] raw() {
        byte[] raw = new byte[size];
        Inflater inflater = new Inflater(true);
        try {
            inflater.setInput(bytes());
            int got = 0;
            while (got < size && !inflater.finished()) got += inflater.inflate(raw, got, size - got);
        } catch (java.util.zip.DataFormatException e) {
            throw new IllegalStateException("damaged chunk", e);
        } finally {
            inflater.end();
        }
        return way == PLANES ? planes(raw, size, false) : raw;
    }

    /** Of light: there are no names in it. */
    static Print printOfLight(Buf raw) {
        MessageDigest sha = sha();
        sha.update((byte) 'L'); // not to be taken for a chunk
        sha.update(raw.data, 0, raw.size);
        Buf.In out = new Buf.In(sha.digest(), 0, 16);
        return new Print(out.i64(), out.i64());
    }

    /** The numbers of the names differ between sessions, so the names themselves are counted. */
    static Print print(Buf raw, List<String> names) {
        MessageDigest sha = sha();
        Buf.In in = new Buf.In(raw.data, 0, raw.size);
        Buf words = new Buf(512);
        for (int sections = in.varint(); sections > 0; sections--) {
            words.clear();
            words.zigzag(in.zigzag());
            int colours = in.varint();
            words.varint(colours);
            for (int n = 0; n < colours; n++) {
                int cell = in.varint();
                words.str(cell >> 4 == 0 ? "" : names.get((cell >> 4) - 1));
                words.u8(cell & 15);
            }
            sha.update(words.data, 0, words.size);
            int indexes = colours == 1 ? 0 : colours <= 256 ? ChunkCopy.CELLS : 2 * ChunkCopy.CELLS;
            sha.update(raw.data, in.at, indexes);
            in.at += indexes;
        }
        Buf.In out = new Buf.In(sha.digest(), 0, 16);
        return new Print(out.i64(), out.i64());
    }

    private static MessageDigest sha() {
        try {
            return MessageDigest.getInstance("SHA-256");
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e); // every Java has it
        }
    }

    void write(Buf b) {
        b.begin(way == DEFLATED ? Format.BODY : Format.PACKED);
        b.i64(print.a);
        b.i64(print.b);
        b.i32(size);
        if (way != DEFLATED) b.u8(way);
        b.bytes(packed, 0, packed.length);
        b.end();
    }

    static Body read(int type, Buf.In in) {
        Print print = new Print(in.i64(), in.i64());
        int size = in.i32(), way = type == Format.BODY ? DEFLATED : in.u8();
        if (way > PLANES) throw new IllegalStateException("packed in a way that is not known, " + way);
        return new Body(print, size, way, java.util.Arrays.copyOfRange(in.data, in.at, in.end));
    }
}
