package blackbox.mod;

import blackbox.core.Category;
import blackbox.core.Event;
import blackbox.core.Level;
import blackbox.core.Link;
import blackbox.mod.mixin.MobEntityAccess;
import blackbox.mod.mixin.PathAccess;
import net.minecraft.entity.Entity;
import net.minecraft.entity.MobEntity;
import net.minecraft.entity.ai.pathing.Path;
import net.minecraft.entity.ai.pathing.PathNode;
import net.minecraft.util.math.MathHelper;

/** The ways mobs find and what becomes of them. We never search ourselves, only look at what the game found. */
public final class Paths {
    /** The same path is told again after this many ticks, or its event would be older than the minute in memory. */
    private static final int TELL_AGAIN = 600;
    private static final int MOST_VISITED = 2000;

    private static int number, visited;
    private static StringBuilder visits;

    private Paths() {
    }

    // ---- searching

    /** Returns when it began, or 0 when it is not worth looking at. */
    public static long begin(Entity who) {
        if (!(who instanceof MobEntity) || !Blackbox.live()) return 0;
        visited = 0;
        visits = Blackbox.wants(Category.AI, Level.TRACE, who) ? new StringBuilder() : null;
        return System.nanoTime();
    }

    /** The search takes a node out of its heap to look around from it. */
    public static void visit(PathNode node) {
        visited++;
        if (visits != null && visited <= MOST_VISITED && Blackbox.live()) node(visits, node);
    }

    /** @param target the entity it goes to, or null when x y z is just a place */
    public static void end(Entity who, long began, Entity target, double x, double y, double z, Path found) {
        if (began == 0) return;
        long nanos = System.nanoTime() - began;
        int looked = visited;
        StringBuilder all = visits;
        visits = null;
        Blackbox.observe(() -> {
            Life life = Life.of(who);
            // the node the game itself makes for the goal
            int gx = MathHelper.floor(x - who.width / 2), gy = MathHelper.floor(y), gz = MathHelper.floor(z - who.width / 2);
            PathNode[] nodes = found == null ? null : ((PathAccess) found).blackbox$nodes();
            PathNode end = found == null ? null : nodes[nodes.length - 1];
            boolean there = end != null && end.x == gx && end.y == gy && end.z == gz;
            String name = found == null ? "path.none" : there ? "path.found" : "path.partial";
            String why = target == null ? "wander" : target == life.target ? "chase" : "follow";
            long tick = Blackbox.recorder().tick();
            Path before = life.path;
            life.path = found;
            if (all != null) Causes.record(new Event(Level.TRACE, "ai", "path.visited", Who.entity(who)).with("count", looked).with("nodes", all));
            if (name.equals(life.pathName) && why.equals(life.pathWhy) && (target == null ? -1 : target.id) == life.pathTarget
                    && tick - life.pathTick < TELL_AGAIN && same(nodes, life.nodes)) {
                life.repeats++;
                return;
            }
            int left = before == null ? 0 : left(before), old = life.pathNumber, repeats = life.repeats;
            life.pathName = name;
            life.pathWhy = why;
            life.pathTarget = target == null ? -1 : target.id;
            life.pathTick = tick;
            life.nodes = nodes;
            life.passed = life.repeats = 0;
            if (found != null) life.pathNumber = ++number;
            long id = Causes.record(Category.AI, Level.DEBUG, who, () -> {
                Event e = new Event(Level.DEBUG, "ai", name, Who.entity(who)).with("target", target == null ? place(gx, gy, gz) : Who.entity(target)).with("why", why);
                if (found != null) e.with("path", "path#" + life.pathNumber).with("len", nodes.length);
                if (end != null && !there) {
                    double dx = gx - end.x, dy = gy - end.y, dz = gz - end.z;
                    e.with("short", Math.sqrt(dx * dx + dy * dy + dz * dz));
                }
                e.with("visited", looked).with("us", nanos / 1000);
                if (repeats > 0) e.with("repeats", repeats); // of the one before
                if (left > 0) e.with("instead", "path#" + old).with("left", left);
                if (found != null) {
                    StringBuilder way = new StringBuilder();
                    for (PathNode n : nodes) node(way, n);
                    e.with("nodes", way);
                }
                return target == null ? e : e.because(Link.Kind.STATE, target == life.target ? life.targetBy : 0, "target");
            });
            if (found == null) return; // what the mob does next it does because of the last path it had
            life.pathBy = id;
            if (target == null) return;
            life.chaseBy = id;
            life.chased = target.id;
        });
    }

    private static boolean same(PathNode[] a, PathNode[] b) {
        if (a == null || b == null) return a == b;
        if (a.length != b.length) return false;
        for (int i = a.length - 1; i >= 0; i--) if (a[i].x != b[i].x || a[i].y != b[i].y || a[i].z != b[i].z) return false;
        return true;
    }

    private static void node(StringBuilder s, PathNode n) {
        s.append('(').append(n.x).append(',').append(n.y).append(',').append(n.z).append(')');
    }

    private static String place(int x, int y, int z) {
        return "(" + x + "," + y + "," + z + ")";
    }

    private static int left(Path path) {
        return Math.max(0, path.length - ((PathAccess) path).blackbox$index());
    }

    // ---- walking

    /** The mob came to a node and takes the next one. */
    public static void passed(MobEntity mob, Path path) {
        Life life = Life.of(mob);
        int now = ((PathAccess) path).blackbox$index();
        if (path == life.path && path.isFinished()) life.path = null;
        if (path.length == 0 || life.nodes == null || !same(life.nodes, ((PathAccess) path).blackbox$nodes()) || now <= life.passed) return;
        life.passed = now;
        if (!Blackbox.wants(Category.AI, Level.DEBUG, mob)) return;
        Blackbox.observe(() -> {
            PathNode at = ((PathAccess) path).blackbox$nodes()[now - 1];
            Causes.record(new Event(Level.DEBUG, "ai", path.isFinished() ? "path.done" : "path.node", Who.entity(mob)).with("path", "path#" + life.pathNumber)
                    .with("node", place(at.x, at.y, at.z)).with("left", left(path)).because(Link.Kind.STATE, life.pathBy, "path"));
        });
    }

    public static void dropped(MobEntity mob, String why) {
        Life life = Life.of(mob);
        Path path = life.path;
        life.path = null;
        life.nodes = null; // found again, it is told again
        if (path == null || path.isFinished() || !Blackbox.wants(Category.AI, Level.DEBUG, mob)) return;
        Blackbox.observe(() -> Causes.record(new Event(Level.DEBUG, "ai", "path.dropped", Who.entity(mob)).with("path", "path#" + life.pathNumber)
                .with("why", why).with("left", left(path)).because(Link.Kind.STATE, life.pathBy, "path")));
    }

    static void compare(MobEntity mob, Life life) {
        Path now = ((MobEntityAccess) mob).blackbox$path();
        if (now == life.path) return;
        if (now == null) dropped(mob, "unknown");
        life.path = now; // given by somebody who did not search: nothing is known of it
    }
}
