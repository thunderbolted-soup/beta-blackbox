package blackbox.mod;

import blackbox.core.Category;
import blackbox.core.Event;
import blackbox.core.Level;
import net.minecraft.world.World;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/**
 * The colour and the light of every side of every block, as they went to the card. An event for each block, at TRACE and only
 * around the player: a section has thousands of sides. The layout is that of Halite's ChunkVertexFormat, 16 bytes for a
 * corner: place in 1/256 of a block from the middle of a region of 8 by 4 by 8 sections, picture, colour.
 */
final class Sides {
    private static final String[] FACING = {"east", "west", "up", "down", "south", "north", "aslant"};
    private static final int[] DX = {1, -1, 0, 0, 0, 0, 0}, DY = {0, 0, 1, -1, 0, 0, 0}, DZ = {0, 0, 0, 0, 1, -1, 0};
    private static final int CORNER = 16;

    private record Side(int x, int y, int z, int facing, int[] colours) {
    }

    private static final List<Side> TAKEN = new ArrayList<>();
    private static MethodHandle data, counts;

    private Sides() {
    }

    static void drop() {
        TAKEN.clear();
    }

    /** A mesh is on its way to the card. */
    static void take(Object mesh, DrawnSection.State s) {
        if (!near(s)) return;
        try {
            if (data == null) {
                MethodHandles.Lookup l = MethodHandles.publicLookup();
                counts = l.findVirtual(mesh.getClass(), "groupCount", MethodType.methodType(int[].class)).asType(MethodType.methodType(int[].class, Object.class));
                data = l.findVirtual(mesh.getClass(), "vertexData", MethodType.methodType(ByteBuffer.class)).asType(MethodType.methodType(ByteBuffer.class, Object.class));
            }
            read((ByteBuffer) data.invokeExact(mesh), (int[]) counts.invokeExact(mesh), s);
        } catch (Throwable t) {
            throw new IllegalStateException(t);
        }
    }

    private static boolean near(DrawnSection.State s) {
        net.minecraft.entity.Entity me = Blackbox.game().player;
        return me != null && Blackbox.wants(Category.RENDER, Level.TRACE, closest(me.x, s.x), closest(me.boundingBox.minY, s.y), closest(me.z, s.z));
    }

    private static double closest(double to, int section) {
        return Math.max(section << 4, Math.min((section << 4) + 16, to));
    }

    private static void read(ByteBuffer from, int[] counts, DrawnSection.State s) {
        ByteBuffer b = from.duplicate().order(ByteOrder.nativeOrder());
        double ox = 64 - (s.x & 7) * 16, oy = 32 - (s.y & 3) * 16, oz = 64 - (s.z & 7) * 16;
        int at = 0;
        for (int facing = 0; facing < counts.length; facing++) {
            for (int i = 0; i < counts[facing]; i++) {
                double x = 0, y = 0, z = 0;
                int[] colours = new int[4];
                for (int c = 0; c < 4; c++, at += CORNER) {
                    x += b.getShort(at) / 1024.0;
                    y += b.getShort(at + 2) / 1024.0;
                    z += b.getShort(at + 4) / 1024.0;
                    colours[c] = (b.get(at + 12) & 255) << 16 | (b.get(at + 13) & 255) << 8 | b.get(at + 14) & 255;
                }
                TAKEN.add(new Side(inside(x + ox, DX[facing]) + (s.x << 4), inside(y + oy, DY[facing]) + (s.y << 4), inside(z + oz, DZ[facing]) + (s.z << 4), facing, colours));
            }
        }
    }

    /** The block behind a side, not the one before it. */
    private static int inside(double middle, int out) {
        return Math.max(0, Math.min(15, (int) Math.floor(middle - out * 0.01)));
    }

    /** They belong to the section that has just been built. The light is that of the place before the side, when it is known. */
    static void tell(DrawnSection.State s, Seen seen) {
        if (TAKEN.isEmpty()) return;
        World world = Blackbox.world();
        Map<Integer, Event> blocks = new TreeMap<>();
        for (Side side : TAKEN) {
            if (!Blackbox.wants(Category.RENDER, Level.TRACE, side.x + 0.5, side.y + 0.5, side.z + 0.5)) continue;
            Event e = blocks.computeIfAbsent((side.y & 15) << 8 | (side.z & 15) << 4 | side.x & 15, k -> new Event(Level.TRACE, "render", "sides", Who.block(world, side.x, side.y, side.z)));
            String name = FACING[side.facing];
            for (int n = 2; e.fields.containsKey(name); n++) name = FACING[side.facing] + n; // grass has two on one side, a flower four aslant
            StringBuilder about = new StringBuilder();
            if (seen != null) about.append(seen.lightAt(side.x + DX[side.facing], side.y + DY[side.facing], side.z + DZ[side.facing])).append(':');
            boolean even = true;
            for (int c : side.colours) even &= c == side.colours[0];
            for (int c = 0; c < (even ? 1 : 4); c++) about.append(c == 0 ? "" : "/").append(String.format("%06x", side.colours[c]));
            e.with(name, about.toString());
        }
        TAKEN.clear();
        for (Event e : blocks.values()) Causes.write(e.because(blackbox.core.Link.Kind.CALL, s.event));
    }
}
