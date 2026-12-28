package blackbox.mod;

import blackbox.core.Category;
import blackbox.core.Event;
import blackbox.core.Level;
import blackbox.core.Link;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.resource.pack.TexturePack;
import net.minecraft.entity.Entity;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.player.PlayerEntity;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.lang.reflect.Field;

/** What the game shows and is not a thing of the world: effects, particles, the arm, the texture pack, the mode of the game. */
public final class Effects {
    private Effects() {
    }

    // ---- World.worldEvent

    public static void worldEvent(PlayerEntity by, int code, int x, int y, int z, int data) {
        if (Blackbox.wants(Category.WORLD, Level.DEBUG)) Blackbox.observe(() -> {
            String means = switch (code) {
                case 1000 -> "dispenser_click";
                case 1001 -> "dispenser_empty";
                case 1002 -> "shot";
                case 1003 -> "door";
                case 1004 -> "fire_put_out";
                case 1005 -> data == 0 ? "record_end" : "record";
                case 2000 -> "smoke";
                case 2001 -> "block_broken";
                default -> "unknown";
            };
            Event e = new Event(Level.DEBUG, "world", "event", by == null ? "world" : Who.entity(by)).with("code", code).with("means", means)
                    .with("at", "(" + x + "," + y + "," + z + ")");
            Causes.record(code == 2001 ? e.with("block", Who.kind(data & 255)).with("meta", data >> 8) : e.with("data", data));
        });
    }

    // ---- particles: thousands a second near lava, so one event for each name and maker in a tick

    private static final int KINDS = 48;
    private static final String[] WHAT = new String[KINDS];
    private static final Entity[] MAKER = new Entity[KINDS];
    private static final int[] COUNT = new int[KINDS];
    private static final long[] CAUSE = new long[KINDS];
    private static final double[] X = new double[KINDS], Y = new double[KINDS], Z = new double[KINDS];
    private static int kinds, depth;

    /** Around everything that has a name; what comes from ParticleManager.addParticle outside of it has none. */
    public static void named(String name, double x, double y, double z) {
        if (depth++ == 0) count(name, x, y, z);
    }

    public static void namedEnd() {
        if (depth > 0) depth--;
    }

    public static void unnamed(Object particle) {
        if (depth == 0 && Blackbox.wants(Category.RENDER, Level.DEBUG)) {
            Entity p = (Entity) particle;
            count(p.getClass().getSimpleName(), p.x, p.y, p.z);
        }
    }

    private static void count(String name, double x, double y, double z) {
        if (!Blackbox.wants(Category.RENDER, Level.DEBUG)) return;
        Entity maker = Causes.current();
        int i = 0;
        while (i < kinds && !(WHAT[i].equals(name) && MAKER[i] == maker)) i++;
        if (i == KINDS) return;
        if (i == kinds) {
            kinds++;
            WHAT[i] = name;
            MAKER[i] = maker;
            COUNT[i] = 0;
            CAUSE[i] = Causes.now();
            X[i] = x;
            Y[i] = y;
            Z[i] = z;
        }
        COUNT[i]++;
    }

    static void beginTick() {
        depth = 0;
    }

    static void endTick() {
        for (int i = 0; i < kinds; i++) {
            Causes.write(new Event(Level.DEBUG, "render", "particles", MAKER[i] == null ? "world" : Who.entity(MAKER[i])).with("what", WHAT[i])
                    .with("count", COUNT[i]).with("first", Who.at(X[i], Y[i], Z[i])).because(Link.Kind.CALL, CAUSE[i]));
            MAKER[i] = null;
        }
        kinds = 0;
        LivingEntity me = Blackbox.game().player;
        if (me.hurtTime > hurt && Blackbox.wants(Category.RENDER, Level.DEBUG)) {
            Causes.write(Causes.read(event("red").with("ticks", me.hurtTime).with("tilt", me.damagedSwingDir), Causes.Field.HEALTH));
        }
        hurt = me.hurtTime;
        look();
    }

    // ---- animation

    private static int hurt;

    private static Event event(String name) {
        return new Event(Level.DEBUG, "render", name, Who.entity(Blackbox.game().player));
    }

    public static void swing(PlayerEntity who) {
        if (Movement.isMe(who) && Blackbox.wants(Category.RENDER, Level.DEBUG)) Blackbox.observe(() -> Causes.record(event("swing").with("again", who.handSwinging)));
    }

    // ---- texture pack

    public static void pack(TexturePack before, TexturePack after) {
        if (before != after) Blackbox.watch(() -> Causes.record(new Event(Level.INFO, "render", "texture_pack", "game")
                .with("from", before == null ? "none" : Personal.clean(before.name)).with("to", Personal.clean(after.name))));
    }

    // ---- things that belong to mods: read by name, absent without the mod

    private static final MethodHandle CREATIVE = ask("creative_isCreative"), FLYING = ask("creative_isFlying");
    private static final Field FRONT = front();
    private static boolean creative, flying, frontView, first = true;

    private static MethodHandle ask(String method) {
        if (!FabricLoader.getInstance().isModLoaded("bhcreative")) return null;
        try {
            Class<?> type = Class.forName("paulevs.bhcreative.interfaces.CreativePlayer");
            return MethodHandles.publicLookup().findVirtual(type, method, MethodType.methodType(boolean.class)).asType(MethodType.methodType(boolean.class, PlayerEntity.class));
        } catch (ReflectiveOperationException | LinkageError e) {
            Blackbox.missing("the creative mode of BHCreative", e);
            return null;
        }
    }

    /** F5 in UniTweaks has a third position. */
    private static Field front() {
        if (!FabricLoader.getInstance().isModLoaded("unitweaks")) return null;
        try {
            return Class.forName("net.danygames2014.unitweaks.util.ModOptions").getField("frontView");
        } catch (ReflectiveOperationException | LinkageError e) {
            Blackbox.missing("the front view of UniTweaks", e);
            return null;
        }
    }

    static void forget() {
        first = true;
        hurt = 0;
    }

    /** At the end of a tick, and right after a command: then the command is the cause. */
    static void look() {
        PlayerEntity p = Blackbox.game().player;
        if (p == null) return;
        try {
            boolean c = CREATIVE != null && (boolean) CREATIVE.invokeExact(p), f = FLYING != null && (boolean) FLYING.invokeExact(p);
            boolean front = FRONT != null && FRONT.getBoolean(null);
            if (first ? c || f : c != creative || f != flying) {
                Event e = new Event(Level.INFO, "world", "mode", Who.entity(p)).with("mode", c ? "creative" : "survival").with("flying", f);
                if (f != flying && !first) e.because(Link.Kind.INPUT, Inputs.pressed(Blackbox.game().options.jumpKey.code));
                Causes.record(e);
            }
            if (!first && front != frontView) Causes.record(new Event(Level.INFO, "render", "view", "game").with("what", "front_view").with("on", front));
            creative = c;
            flying = f;
            frontView = front;
            first = false;
        } catch (Throwable t) {
            throw new IllegalStateException(t);
        }
    }
}
