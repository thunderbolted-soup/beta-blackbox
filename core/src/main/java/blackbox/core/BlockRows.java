package blackbox.core;

/**
 * What changed in the world in one tick, one record: [tick] and for every block how far it is from the one before, its
 * state and metadata now, how it came about and which event is behind it. About eight bytes each before compression.
 */
final class BlockRows {
    private final Buf into;
    private boolean open;
    private int x, y, z;
    private long cause;

    BlockRows(Buf into) {
        this.into = into;
    }

    /** @param cause number of an event, 0 when there is none, below zero when its level was off */
    void add(long tick, int x, int y, int z, int state, int meta, int how, long cause) {
        if (!open) {
            into.begin(Format.BLOCKS);
            into.i64(tick);
            this.x = this.y = this.z = 0;
            this.cause = 0;
            open = true;
        }
        into.zigzag(x - this.x);
        into.zigzag(y - this.y);
        into.zigzag(z - this.z);
        into.varint(state);
        into.u8(meta);
        into.varint(how);
        into.zigzag(cause - this.cause);
        this.x = x;
        this.y = y;
        this.z = z;
        this.cause = cause;
    }

    void end() {
        if (open) into.end();
        open = false;
    }

    interface Row {
        void at(int x, int y, int z, int cell, int how, long cause);
    }

    /** Blocks of one chunk that are not what was known; there can be hundreds in every new chunk, so they go by column. */
    static final class Different {
        private final Buf places = new Buf(1 << 10), cells = new Buf(1 << 10);
        private int count, last;

        void add(int place, int cell) {
            places.zigzag((long) place - last);
            cells.varint(cell);
            last = place;
            count++;
        }

        void write(Buf into, long tick, int chunkX, int chunkZ, int how) {
            into.begin(Format.DIFFERENT);
            into.i64(tick);
            into.i32(chunkX);
            into.i32(chunkZ);
            into.varint(how);
            into.varint(count);
            into.bytes(places.data, 0, places.size);
            into.bytes(cells.data, 0, cells.size);
            into.end();
            places.clear();
            cells.clear();
            count = last = 0;
        }
    }

    /** Either kind of record, from behind the tick on. */
    static void read(int type, Buf.In in, Row row) {
        if (type == Format.BLOCKS) {
            read(in, row);
            return;
        }
        int chunkX = in.i32(), chunkZ = in.i32(), how = in.varint(), count = in.varint(), place = 0;
        Buf.In cells = new Buf.In(in.data, in.at, in.end);
        for (int i = 0; i < count; i++) cells.zigzag();
        for (int i = 0; i < count; i++) {
            place += (int) in.zigzag();
            row.at(chunkX << 4 | place & 15, place >> 8, chunkZ << 4 | place >> 4 & 15, cells.varint(), how, 0);
        }
    }

    /** From behind the tick to the end of the record. */
    static void read(Buf.In in, Row row) {
        int x = 0, y = 0, z = 0;
        long cause = 0;
        while (in.at < in.end) {
            x += (int) in.zigzag();
            y += (int) in.zigzag();
            z += (int) in.zigzag();
            int state = in.varint(), meta = in.u8(), how = in.varint();
            cause += in.zigzag();
            row.at(x, y, z, state << 4 | meta & 15, how, cause);
        }
    }
}
