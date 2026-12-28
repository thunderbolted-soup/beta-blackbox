package blackbox.core;

/**
 * What the renderer had to do in a frame. There is a row only for a frame that is different from the one before it: what it
 * says holds until the next one. Sections are cubes of 16 blocks.
 */
public final class DrawnFrame {
    public int frame;
    /** Drawn, in sight, and kept by the renderer. */
    public int sections, visible, loaded;
    /** Sections in sight that wait to be built again, that are being built by other threads, and that were finished in this frame. */
    public int waiting, building, built;
    public int drawCalls;
    /** Drawn, there in all, and chests and signs that were drawn. */
    public int entities, entitiesInAll, blockEntities;

    private int[] all() {
        return new int[]{sections, visible, loaded, waiting, building, built, drawCalls, entities, entitiesInAll, blockEntities};
    }

    boolean sameAs(DrawnFrame b) {
        return b != null && java.util.Arrays.equals(all(), b.all());
    }

    DrawnFrame copy() {
        Buf b = new Buf(64);
        write(b);
        Buf.In in = new Buf.In(b.data, 0, b.size);
        in.u8();
        in.i32();
        return read(in);
    }

    void write(Buf b) {
        b.begin(Format.DRAWN);
        b.i32(frame);
        for (int n : all()) b.varint(n);
        b.end();
    }

    static DrawnFrame read(Buf.In in) {
        DrawnFrame d = new DrawnFrame();
        d.frame = in.i32();
        d.sections = in.varint();
        d.visible = in.varint();
        d.loaded = in.varint();
        d.waiting = in.varint();
        d.building = in.varint();
        d.built = in.varint();
        d.drawCalls = in.varint();
        d.entities = in.varint();
        d.entitiesInAll = in.varint();
        d.blockEntities = in.varint();
        return d;
    }
}
