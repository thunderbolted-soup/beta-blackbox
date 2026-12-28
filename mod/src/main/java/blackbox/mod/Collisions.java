package blackbox.mod;

import blackbox.core.Category;
import blackbox.core.Event;
import blackbox.core.InTheWay;
import blackbox.core.Level;
import net.minecraft.block.Block;
import net.minecraft.entity.Entity;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.MathHelper;

import java.util.Arrays;
import java.util.List;

/**
 * Entity.move seen from inside: what was asked, what came out of it, and which block was in the way. DEBUG for the
 * player, TRACE for everybody else. The boxes belong to a pool of the game, so only their numbers are taken.
 */
public final class Collisions {
    private static final int BOX = InTheWay.BOX;

    private static Entity moving;
    private static final double[] asked = new double[3], used = new double[3], from = new double[BOX];
    private static double[] boxes = new double[16 * BOX];
    private static int count;
    private static boolean looked;

    // the last ones told about the player: standing still would repeat them every tick
    private static double[] toldBoxes = new double[0];
    private static final double[] toldMove = new double[BOX];
    private static String toldBy;

    private Collisions() {
    }

    static void beginTick() {
        moving = null;
    }

    static void meet() {
        toldBoxes = new double[0];
        toldBy = null;
    }

    /** Start of Entity.move, for every entity: this line is all that it costs when nobody asks. */
    public static void begin(Entity e, double dx, double dy, double dz) {
        if (!(Movement.isMe(e) ? Blackbox.wants(Category.MOVE, Level.DEBUG) : Blackbox.wants(Category.MOVE, Level.TRACE, e)) || moving != null) return;
        moving = e;
        looked = false;
        count = 0;
        set(asked, dx, dy, dz);
        set(used, dx, dy, dz);
        copy(e.boundingBox, from, 0);
    }

    /** The boxes that the move is about to be checked against. A cobweb and sneaking have cut the move by now. */
    public static void among(Entity e, List<?> found, double dx, double dy, double dz) {
        if (e != moving || looked) return;
        looked = true;
        set(used, dx, dy, dz);
        count = found.size();
        if (boxes.length < count * BOX) boxes = new double[count * BOX * 2];
        for (int i = 0; i < count; i++) copy((Box) found.get(i), boxes, i * BOX);
    }

    /** End of Entity.move. */
    public static void end(Entity e) {
        if (e != moving) return;
        moving = null;
        Blackbox.observe(() -> tell(e));
    }

    private static void tell(Entity e) {
        boolean me = Movement.isMe(e);
        double[] to = new double[BOX];
        copy(e.boundingBox, to, 0);
        if (looked && !(me && sameBoxes())) {
            StringBuilder all = new StringBuilder();
            for (int i = 0; i < count; i++) all.append(i == 0 ? "" : " ").append(name(e, i)).append(InTheWay.shape(boxes, i));
            Causes.record(new Event(me ? Level.DEBUG : Level.TRACE, "move", "boxes", Who.entity(e)).with("count", count).with("boxes", count == 0 ? "none" : all));
            if (me) toldBoxes = Arrays.copyOf(boxes, count * BOX);
        }
        String names = InTheWay.told(InTheWay.blockers(from, used, boxes, count), i -> name(e, i));
        double[] move = {asked[0], asked[1], asked[2], to[0] - from[0], to[1] - from[1], to[2] - from[2]};
        if (me && names.equals(toldBy) && Arrays.equals(move, toldMove)) return;
        if (me) {
            toldBy = names;
            System.arraycopy(move, 0, toldMove, 0, BOX);
        }
        Event step = new Event(me ? Level.DEBUG : Level.TRACE, "move", "step", Who.entity(e)).with("askX", move[0]).with("askY", move[1]).with("askZ", move[2])
                .with("gotX", move[3]).with("gotY", move[4]).with("gotZ", move[5]).with("by", names);
        if (!Arrays.equals(asked, used)) step.with("cut", used[1] != asked[1] ? "web" : "sneak");
        if (move[4] > Math.max(used[1], 0) + 1e-6) step.with("up", "stepped");
        Causes.record(step);
    }

    private static boolean sameBoxes() {
        return toldBoxes.length == count * BOX && Arrays.equals(boxes, 0, count * BOX, toldBoxes, 0, count * BOX);
    }

    private static String name(Entity e, int box) {
        int at = box * BOX, x = MathHelper.floor(boxes[at]), y = MathHelper.floor(boxes[at + 1]), z = MathHelper.floor(boxes[at + 2]);
        if (e.world.isPosLoaded(x, y, z) && Block.BLOCKS[e.world.getBlockId(x, y, z)] != null && e.world.getBlockId(x, y, z) != 0) return Who.block(e.world, x, y, z);
        for (Object o : e.world.entities) { // a boat, or somebody else who can be stood on
            Box b = ((Entity) o).boundingBox;
            if (b.minX == boxes[at] && b.minY == boxes[at + 1] && b.minZ == boxes[at + 2]) return Who.entity((Entity) o);
        }
        return "unknown@(" + x + "," + y + "," + z + ")";
    }

    private static void set(double[] to, double x, double y, double z) {
        to[0] = x;
        to[1] = y;
        to[2] = z;
    }

    private static void copy(Box b, double[] to, int at) {
        to[at] = b.minX;
        to[at + 1] = b.minY;
        to[at + 2] = b.minZ;
        to[at + 3] = b.maxX;
        to[at + 4] = b.maxY;
        to[at + 5] = b.maxZ;
    }
}
