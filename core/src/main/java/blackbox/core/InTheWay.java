package blackbox.core;

/**
 * Which box stopped a move, by the sum the game does itself. The mod and the agent of the plain game ask the same code, so that
 * their move.step can be laid side by side. A box is six numbers: min x y z, max x y z.
 */
public final class InTheWay {
    public static final int BOX = 6;
    /** The order in which the game tries the axes: down or up first, then along x, then along z. */
    private static final int[] ORDER = {1, 0, 2};

    private InTheWay() {
    }

    /** For every axis the number of the box that decided it, or -1. */
    public static int[] blockers(double[] from, double[] move, double[] boxes, int count) {
        int[] by = {-1, -1, -1};
        double[] at = from.clone();
        for (int axis : ORDER) {
            double d = move[axis];
            int a = axis == 0 ? 1 : 0, b = axis == 2 ? 1 : 2; // the other two
            for (int i = 0; i < count; i++) {
                int box = i * BOX;
                if (at[a + 3] <= boxes[box + a] || at[a] >= boxes[box + a + 3] || at[b + 3] <= boxes[box + b] || at[b] >= boxes[box + b + 3]) continue;
                double room = d > 0 && at[axis + 3] <= boxes[box + axis] ? boxes[box + axis] - at[axis + 3]
                        : d < 0 && at[axis] >= boxes[box + axis + 3] ? boxes[box + axis + 3] - at[axis] : d;
                if (Math.abs(room) < Math.abs(d)) {
                    d = room;
                    by[axis] = i;
                }
            }
            at[axis] += d;
            at[axis + 3] += d;
        }
        return by;
    }

    /** y:stone@(8,100,8) x:..., in the order of the game; none. The names are asked for only where they are needed. */
    public static String told(int[] by, java.util.function.IntFunction<String> name) {
        StringBuilder s = new StringBuilder();
        for (int axis : ORDER) if (by[axis] >= 0) s.append(s.length() == 0 ? "" : " ").append("xyz".charAt(axis)).append(':').append(name.apply(by[axis]));
        return s.length() == 0 ? "none" : s.toString();
    }

    /** Nothing for a full block, otherwise its corners inside the block. */
    public static String shape(double[] boxes, int box) {
        StringBuilder s = new StringBuilder();
        boolean full = true;
        for (int i = 0; i < BOX; i++) {
            double v = boxes[box * BOX + i] - Math.floor(boxes[box * BOX + i % 3]);
            full &= v == i / 3;
            s.append(i == 0 ? "[" : i == 3 ? ".." : ",").append(Event.show(v));
        }
        return full ? "" : s.append(']').toString();
    }
}
