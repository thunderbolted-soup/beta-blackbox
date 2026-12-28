package blackbox.mod.viewer;

import blackbox.core.BlockChange;
import blackbox.core.Event;
import blackbox.core.PlayerTick;
import blackbox.core.Reel;
import blackbox.mod.Words;
import net.minecraft.client.render.Tessellator;
import net.minecraft.util.math.Box;
import org.lwjgl.opengl.GL11;

import java.util.ArrayList;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** What the game does not show: boxes, the way the player came, what a move asked for and what it got, blocks that changed. */
final class Layers {
    enum Layer { BOX, WAY, COLLISIONS, MOVE, CHANGES }

    /** Kept for the next recording. */
    static final EnumSet<Layer> ON = EnumSet.noneOf(Layer.class);
    private static final int WAY = 100;
    /** More of them would be a wall of lines. */
    private static final int MOST = 1500;

    private final Track track;
    private final Reel reel;
    private final List<Event> steps = new ArrayList<>();
    private final Map<Long, Event> events = new HashMap<>();

    Layers(Reel reel, Track track) {
        this.track = track;
        this.reel = reel;
        for (Event e : reel.recording.events) {
            events.put(e.id, e);
            if (e.category.equals("move") && e.name.equals("step") && e.who.startsWith("player")) steps.add(e);
        }
    }

    // ---- in the world

    /** @param x and the others: where the zero of the picture is */
    void draw(ReplayWorld world, long tick, float part, double x, double y, double z) {
        if (ON.isEmpty()) return;
        GL11.glPushAttrib(GL11.GL_ENABLE_BIT | GL11.GL_LINE_BIT | GL11.GL_COLOR_BUFFER_BIT | GL11.GL_DEPTH_BUFFER_BIT | GL11.GL_CURRENT_BIT);
        GL11.glPushMatrix();
        GL11.glTranslated(-x, -y, -z);
        GL11.glDisable(GL11.GL_TEXTURE_2D);
        GL11.glDisable(GL11.GL_LIGHTING);
        GL11.glDisable(GL11.GL_FOG);
        GL11.glDisable(GL11.GL_ALPHA_TEST);
        GL11.glEnable(GL11.GL_BLEND);
        GL11.glBlendFunc(GL11.GL_SRC_ALPHA, GL11.GL_ONE_MINUS_SRC_ALPHA);
        GL11.glDepthMask(false);
        GL11.glLineWidth(2);
        try {
            GL11.glDisable(GL11.GL_DEPTH_TEST); // what is behind something is there too, but faint
            all(world, tick, part, 0.3F);
            GL11.glEnable(GL11.GL_DEPTH_TEST);
            all(world, tick, part, 1);
        } finally {
            GL11.glPopMatrix();
            GL11.glPopAttrib();
        }
    }

    private void all(ReplayWorld world, long tick, float part, float strong) {
        if (ON.contains(Layer.CHANGES)) {
            List<BlockChange> now = reel.changes(tick);
            for (int i = 0; i < Math.min(now.size(), MOST); i++) {
                BlockChange c = now.get(i);
                float[] colour = c.now.equals("air") ? new float[]{1, 0.3F, 0.2F} : c.was == null || c.was.equals("air") ? new float[]{0.3F, 1, 0.3F} : new float[]{1, 0.7F, 0.1F};
                box(c.x - 0.01, c.y - 0.01, c.z - 0.01, c.x + 1.01, c.y + 1.01, c.z + 1.01, colour[0], colour[1], colour[2], strong);
            }
        }
        if (track.empty()) return;
        PlayerTick now = track.at(tick), was = track.at(tick - 1);
        if (Math.abs(now.x - was.x) + Math.abs(now.feetY - was.feetY) + Math.abs(now.z - was.z) > 8) was = now;
        if (ON.contains(Layer.WAY)) way(tick, strong);
        if (ON.contains(Layer.COLLISIONS)) {
            Box near = Box.create(now.x - 1.8, now.feetY - 1.5, now.z - 1.8, now.x + 1.8, now.feetY + 3.3, now.z + 1.8);
            for (Object o : world.getEntityCollisions(null, near)) {
                Box b = (Box) o;
                boolean in = in(b, now);
                box(b.minX, b.minY, b.minZ, b.maxX, b.maxY, b.maxZ, in ? 1 : 0.4F, in ? 0.1F : 0.7F, in ? 0.6F : 1, strong * (in ? 1 : 0.8F));
            }
        }
        if (ON.contains(Layer.BOX)) {
            double left = 1 - part;
            player(now.x + (was.x - now.x) * left, now.feetY + (was.feetY - now.feetY) * left, now.z + (was.z - now.z) * left, 1, 1, 1, strong);
        }
        if (ON.contains(Layer.MOVE)) move(was, now, strong);
    }

    /** The player is inside of it, be it by a hair: that is what holds the feet. */
    private static boolean in(Box b, PlayerTick p) {
        return b.maxX > p.x - 0.3 && b.minX < p.x + 0.3 && b.maxZ > p.z - 0.3 && b.minZ < p.z + 0.3 && b.maxY > p.feetY && b.minY < p.feetY + 1.8;
    }

    /** The box where the move began, where it was to end and where it ended, and arrows to both from the side that goes ahead. */
    private static void move(PlayerTick was, PlayerTick now, float strong) {
        player(was.x + now.askX, was.feetY + now.askY, was.z + now.askZ, 1, 0.85F, 0.1F, strong);
        player(now.x, now.feetY, now.z, 0.2F, 1, 0.4F, strong);
        double x = was.x + Math.signum(now.askX) * 0.3, z = was.z + Math.signum(now.askZ) * 0.3, y = was.feetY + 0.9;
        arrow(x, y, z, now.askX, now.askY, now.askZ, 1, 0.85F, 0.1F, strong);
        arrow(x, y + 0.1, z, now.x - was.x, now.feetY - was.feetY, now.z - was.z, 0.2F, 1, 0.4F, strong);
    }

    private static void arrow(double x, double y, double z, double dx, double dy, double dz, float r, float g, float b, float a) {
        double length = Math.sqrt(dx * dx + dy * dy + dz * dz);
        if (length < 1e-4) return;
        Tessellator t = Tessellator.INSTANCE;
        t.start(GL11.GL_LINES);
        t.color(r, g, b, a);
        line(t, x, y, z, x + dx, y + dy, z + dz);
        double back = Math.min(0.08, length / 2) / length, flat = Math.hypot(dx, dz), sx = flat < 1e-6 ? 0.04 : -dz / flat * 0.04, sz = flat < 1e-6 ? 0 : dx / flat * 0.04;
        line(t, x + dx, y + dy, z + dz, x + dx * (1 - back) + sx, y + dy * (1 - back), z + dz * (1 - back) + sz);
        line(t, x + dx, y + dy, z + dz, x + dx * (1 - back) - sx, y + dy * (1 - back), z + dz * (1 - back) - sz);
        t.draw();
    }

    /** Blue is standing, green is walking, red is faster than anybody runs. */
    private void way(long tick, float strong) {
        Tessellator t = Tessellator.INSTANCE;
        t.start(GL11.GL_LINES);
        for (long at = Math.max(track.rows.get(0).tick + 1, tick - WAY); at <= tick; at++) {
            PlayerTick a = track.at(at - 1), b = track.at(at);
            double dx = b.x - a.x, dy = b.feetY - a.feetY, dz = b.z - a.z, far = Math.sqrt(dx * dx + dy * dy + dz * dz);
            if (far > 8) continue;
            float fast = (float) Math.min(1, far * 20 / 12), old = 1 - (tick - at) / (float) (WAY * 1.3);
            t.color(Math.max(0, fast * 2 - 0.8F), 1 - Math.abs(fast - 0.36F) * 1.5F < 0 ? 0 : 1 - Math.abs(fast - 0.36F) * 1.5F, Math.max(0, 1 - fast * 4), strong * old);
            line(t, a.x, a.feetY + 0.03, a.z, b.x, b.feetY + 0.03, b.z);
        }
        t.draw();
    }

    private static void player(double x, double feet, double z, float r, float g, float b, float a) {
        box(x - 0.3, feet, z - 0.3, x + 0.3, feet + 1.8, z + 0.3, r, g, b, a);
    }

    private static void box(double x0, double y0, double z0, double x1, double y1, double z1, float r, float g, float b, float a) {
        Tessellator t = Tessellator.INSTANCE;
        t.start(GL11.GL_LINES);
        t.color(r, g, b, a);
        double[] x = {x0, x1}, y = {y0, y1}, z = {z0, z1};
        for (int i = 0; i < 2; i++) for (int j = 0; j < 2; j++) {
            line(t, x0, y[i], z[j], x1, y[i], z[j]);
            line(t, x[i], y0, z[j], x[i], y1, z[j]);
            line(t, x[i], y[j], z0, x[i], y[j], z1);
        }
        t.draw();
    }

    private static void line(Tessellator t, double x0, double y0, double z0, double x1, double y1, double z1) {
        t.vertex(x0, y0, z0);
        t.vertex(x1, y1, z1);
    }

    // ---- in words

    /** What stands for the layers under the picture: the move, and the changed block one points at. */
    List<String> words(ReplayWorld world, long tick, int[] pointed) {
        List<String> all = new ArrayList<>();
        if (ON.contains(Layer.COLLISIONS) && !track.empty()) {
            PlayerTick p = track.at(tick);
            double deep = 0;
            for (Object o : world.getEntityCollisions(null, Box.create(p.x - 0.3, p.feetY, p.z - 0.3, p.x + 0.3, p.feetY + 1.8, p.z + 0.3))) if (in((Box) o, p)) deep = Math.max(deep, ((Box) o).maxY - p.feetY);
            if (deep > 0) all.add(Words.get("blackbox.view.sunk", deep < 0.001 ? String.format(Locale.ROOT, "%.1e", deep) : String.format(Locale.ROOT, "%.3f", deep)));
        }
        if (ON.contains(Layer.MOVE) && !track.empty()) {
            PlayerTick now = track.at(tick), was = track.at(tick - 1);
            String by = by(tick, now, was);
            all.add(Words.get("blackbox.view.move", three(now.askX, now.askY, now.askZ), three(now.x - was.x, now.feetY - was.feetY, now.z - was.z)));
            if (by != null) all.add(Words.get("blackbox.view.move.by", by));
        }
        if (ON.contains(Layer.CHANGES)) {
            List<BlockChange> now = reel.changes(tick);
            BlockChange one = null;
            if (pointed != null) for (BlockChange c : now) if (c.x == pointed[0] && c.y == pointed[1] && c.z == pointed[2]) one = c;
            if (one == null && now.size() == 1) one = now.get(0);
            if (one != null) {
                Event e = one.event == null ? null : events.get(one.event);
                all.add(one.x + " " + one.y + " " + one.z + ": " + (one.was == null ? "?" : one.was) + " -> " + one.now + ", " + (e == null ? one.how : one.how + ", " + Happenings.tell(e)));
            } else if (!now.isEmpty()) all.add(Words.get("blackbox.view.changes", now.size()));
        }
        return all;
    }

    /** Written only when it is another one than before; a tick that got what it asked for was not held by anything. */
    private String by(long tick, PlayerTick now, PlayerTick was) {
        if (Math.abs(now.x - was.x - now.askX) + Math.abs(now.feetY - was.feetY - now.askY) + Math.abs(now.z - was.z - now.askZ) < 1e-6) return null;
        Event last = null;
        for (Event e : steps) {
            if (e.tick > tick) break;
            last = e;
        }
        Object by = last == null ? null : last.fields.get("by");
        return by == null || by.equals("none") ? null : by.toString();
    }

    private static String three(double x, double y, double z) {
        return String.format(Locale.ROOT, "%.3f %.3f %.3f", x, y, z);
    }
}
