package blackbox.mod;

import blackbox.core.Category;
import blackbox.core.Event;
import blackbox.core.Level;
import net.minecraft.client.Minecraft;
import net.minecraft.entity.Entity;
import sun.misc.Unsafe;

import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;

/**
 * Compares the plain fields of the player, the world and the entities around with a tick before, those added by mods
 * too: what changed without an event of its own is told by its name. See docs/adr/0015 and docs/fields.tsv.
 * Numbers, yes and no, and references to entities. Never text: it may hold the name of the player.
 */
final class Fields {
    private static final double NEAR = 16;
    private static final int MOST = 32, WINDOW = 200, OFTEN = 20;
    private static final byte INT = 0, LONG = 1, FLOAT = 2, DOUBLE = 3, BOOLEAN = 4, BYTE = 5, SHORT = 6, CHAR = 7, ENTITY = 8;

    /** What is known about a field in advance: its readable name and the answer for the local player and for others. */
    private record Known(String name, boolean quietMe, boolean eachTickMe, boolean quiet, boolean eachTick) {
    }

    /** One for every class: where its fields lie. Made once, so that reading needs neither reflection nor boxing. */
    private static final class Plan {
        String[] names;
        long[] at;
        byte[] type;
        /** Changes by itself: goes to TRACE. */
        boolean[] noisy;
        int[] changes;
        int looked;
    }

    private static final class Seen {
        Plan plan;
        long[] values;
        long tick;
    }

    private static final Unsafe UNSAFE = unsafe();
    private static final Map<String, Known> KNOWN = new HashMap<>();
    private static final Map<String, String> OWNERS = new HashMap<>();
    private static final Map<Class<?>, Plan> PLANS = new IdentityHashMap<>(), PLANS_ME = new IdentityHashMap<>();
    private static final Map<Object, Seen> SEEN = new IdentityHashMap<>();
    private static int from;

    static {
        try (InputStream in = Fields.class.getResourceAsStream("/blackbox/fields.tsv");
             BufferedReader lines = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8))) {
            for (String line; (line = lines.readLine()) != null; ) {
                String[] c = line.split("\t");
                KNOWN.put(c[0], new Known(c[1], quiet(c[2]), c[2].equals("each_tick"), quiet(c[3]), c[3].equals("each_tick")));
            }
        } catch (Exception e) {
            Blackbox.missing("the list of known fields", e);
        }
    }

    private Fields() {
    }

    private static boolean quiet(String answer) {
        return !answer.equals("watch") && !answer.equals("each_tick");
    }

    private static Unsafe unsafe() {
        try {
            Field f = Unsafe.class.getDeclaredField("theUnsafe");
            f.setAccessible(true);
            return (Unsafe) f.get(null);
        } catch (ReflectiveOperationException e) {
            Blackbox.missing("fields", e);
            return null;
        }
    }

    static void forget() {
        SEEN.clear();
    }

    /** The end of a tick, after everything that has events of its own. */
    static void endTick(Minecraft mc) {
        if (UNSAFE == null) return;
        if (!Blackbox.wants(Category.FIELD, Level.DEBUG)) {
            if (!SEEN.isEmpty()) SEEN.clear(); // what changes meanwhile must not come out as one change later
            return;
        }
        long start = System.nanoTime(), tick = Blackbox.recorder().tick();
        Entity me = mc.player;
        compare(me, me, true, tick);
        compare(mc.world, null, false, tick);
        compare(mc.world.getProperties(), null, false, tick);
        List<?> all = mc.world.entities;
        int size = all.size(), done = 0;
        if (from >= size) from = 0;
        int i = from;
        for (int n = 0; n < size && done < MOST; n++, i++) {
            if (i >= size) i = 0;
            Entity e = (Entity) all.get(i);
            if (e == me || Math.abs(e.x - me.x) > NEAR || Math.abs(e.y - me.y) > NEAR || Math.abs(e.z - me.z) > NEAR) continue;
            compare(e, e, false, tick);
            done++;
        }
        from = done == MOST ? i : 0; // a crowd takes turns
        if (tick % WINDOW == 0) {
            SEEN.values().removeIf(s -> s.tick < tick - WINDOW);
            PLANS.values().forEach(Fields::renew);
            PLANS_ME.values().forEach(Fields::renew);
        }
        Cost.part("field", start);
    }

    private static void renew(Plan p) {
        Arrays.fill(p.changes, 0);
        p.looked = 0;
    }

    private static void compare(Object what, Entity entity, boolean me, long tick) {
        Seen s = SEEN.get(what);
        if (s == null) {
            s = new Seen();
            Map<Class<?>, Plan> plans = me ? PLANS_ME : PLANS;
            s.plan = plans.get(what.getClass());
            if (s.plan == null) plans.put(what.getClass(), s.plan = plan(what.getClass(), me));
            s.values = new long[s.plan.at.length];
            for (int i = 0; i < s.values.length; i++) s.values[i] = read(what, s.plan.type[i], s.plan.at[i]);
            s.tick = tick;
            SEEN.put(what, s);
            return;
        }
        s.tick = tick;
        Plan p = s.plan;
        p.looked++;
        long[] values = s.values, at = p.at;
        byte[] type = p.type;
        for (int i = 0; i < at.length; i++) {
            long now = read(what, type[i], at[i]);
            if (now != values[i]) {
                changed(p, i, entity, what, values[i], now);
                values[i] = now;
            }
        }
    }

    private static long read(Object o, byte type, long at) {
        return switch (type) {
            case INT -> UNSAFE.getInt(o, at);
            case LONG -> UNSAFE.getLong(o, at);
            case FLOAT -> Float.floatToRawIntBits(UNSAFE.getFloat(o, at));
            case DOUBLE -> Double.doubleToRawLongBits(UNSAFE.getDouble(o, at));
            case BOOLEAN -> UNSAFE.getBoolean(o, at) ? 1 : 0;
            case BYTE -> UNSAFE.getByte(o, at);
            case SHORT -> UNSAFE.getShort(o, at);
            case CHAR -> UNSAFE.getChar(o, at);
            default -> {
                Entity e = (Entity) UNSAFE.getObject(o, at);
                yield e == null ? -1 : e.id;
            }
        };
    }

    private static void changed(Plan p, int i, Entity entity, Object what, long was, long now) {
        if (!p.noisy[i]) {
            p.changes[i]++;
            if (p.changes[i] >= OFTEN && p.changes[i] * 4 > p.looked) { // a timer that some mod counts down, for example
                p.noisy[i] = true;
                Causes.write(new Event(Level.DEBUG, "field", "noisy", who(entity)).with("field", p.names[i]).with("changes", p.changes[i]).with("in", p.looked));
            }
        }
        Level level = p.noisy[i] ? Level.TRACE : Level.DEBUG;
        if (level == Level.TRACE && !(entity == null ? Blackbox.wants(Category.FIELD, level) : Blackbox.wants(Category.FIELD, level, entity))) return;
        Causes.write(new Event(level, "field", "change", who(entity)).with("field", p.names[i])
                .with("was", show(p.type[i], was, null)).with("now", show(p.type[i], now, p.type[i] == ENTITY ? (Entity) UNSAFE.getObject(what, p.at[i]) : null)));
    }

    private static String who(Entity e) {
        return e == null ? "world" : Who.entity(e);
    }

    private static Object show(byte type, long value, Entity now) {
        return switch (type) {
            case FLOAT -> (double) Float.intBitsToFloat((int) value);
            case DOUBLE -> Double.longBitsToDouble(value);
            case BOOLEAN -> value != 0;
            case ENTITY -> now != null ? Who.entity(now) : value < 0 ? "none" : "#" + value;
            default -> value;
        };
    }

    // ---- once for each class

    private static Plan plan(Class<?> of, boolean me) {
        List<Field> found = new ArrayList<>();
        for (Class<?> c = of; c != null && c != Object.class; c = c.getSuperclass()) {
            for (Field f : c.getDeclaredFields()) {
                if (Modifier.isStatic(f.getModifiers()) || f.getName().contains("blackbox$") || type(f.getType()) < 0) continue;
                Known k = KNOWN.get(f.getName());
                if (k != null) OWNERS.putIfAbsent(c.getName(), k.name.substring(0, k.name.indexOf('.')));
                if (k == null || !(me ? k.quietMe : k.quiet)) found.add(f);
            }
        }
        Plan p = new Plan();
        int n = found.size();
        p.names = new String[n];
        p.at = new long[n];
        p.type = new byte[n];
        p.noisy = new boolean[n];
        p.changes = new int[n];
        for (int i = 0; i < n; i++) {
            Field f = found.get(i);
            Known k = KNOWN.get(f.getName());
            String owner = f.getDeclaringClass().getName();
            p.names[i] = k != null ? k.name : OWNERS.getOrDefault(owner, owner.substring(owner.lastIndexOf('.') + 1)) + "." + f.getName();
            p.at[i] = UNSAFE.objectFieldOffset(f);
            p.type[i] = type(f.getType());
            p.noisy[i] = k != null && (me ? k.eachTickMe : k.eachTick);
        }
        return p;
    }

    private static byte type(Class<?> t) {
        return t == int.class ? INT : t == long.class ? LONG : t == float.class ? FLOAT : t == double.class ? DOUBLE : t == boolean.class ? BOOLEAN
                : t == byte.class ? BYTE : t == short.class ? SHORT : t == char.class ? CHAR : Entity.class.isAssignableFrom(t) ? ENTITY : -1;
    }
}
