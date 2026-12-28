package blackbox.mod;

import blackbox.core.Event;
import blackbox.core.Level;
import blackbox.core.Link;
import blackbox.mod.mixin.EntityAccess;
import blackbox.mod.mixin.PortalAccess;
import net.minecraft.entity.player.ClientPlayerEntity;
import net.minecraft.util.math.MathHelper;
import net.minecraft.world.LightType;
import net.minecraft.world.World;

/** What the local player is in and what is around: compared once a tick, told when it changes. */
final class Surroundings {
    private static final String[] NAMES = {"water", "lava", "ladder", "portal", "in_wall", "fire", "air"};
    private static final int PORTAL = 3, FIRE = 5, AIR = 6;
    /** Light alone changes at every step near a torch. */
    private static final int LIGHT_EVERY = 10;

    private static final boolean[] WAS = new boolean[NAMES.length], NOW = new boolean[NAMES.length];
    private static final long[] SINCE = new long[NAMES.length], STARTED = new long[NAMES.length];
    private static ClientPlayerEntity me;
    private static float charge;
    private static int air;

    private static int atX, atY, atZ, under, head, sky, light;
    private static String biome;
    private static long told;
    private static boolean known;

    private Surroundings() {
    }

    static void forget() {
        known = false;
        me = null;
    }

    /** End of the tick, after Movement has told how fire and thirst for air began. */
    static void endTick(ClientPlayerEntity p) {
        long tick = Blackbox.recorder().tick();
        if (p != me) {
            me = p;
            java.util.Arrays.fill(WAS, false);
            known = false;
        }
        NOW[0] = ((EntityAccess) p).blackbox$inWater();
        NOW[1] = p.isTouchingLava();
        NOW[2] = p.isOnLadder();
        NOW[PORTAL] = ((PortalAccess) p).blackbox$inPortal();
        NOW[4] = p.isInsideWall();
        NOW[FIRE] = p.fireTicks > 0;
        NOW[AIR] = p.air < 300;
        for (int i = 0; i < NAMES.length; i++) {
            if (NOW[i] == WAS[i]) continue;
            if (NOW[i]) begin(i, tick);
            else end(i, p, tick);
            WAS[i] = NOW[i];
        }
        charge = p.screenDistortion;
        air = p.air;
        around(p, tick);
    }

    private static void begin(int i, long tick) {
        SINCE[i] = tick;
        STARTED[i] = i == FIRE ? Causes.last(Causes.Field.FIRE) : i == AIR ? Causes.last(Causes.Field.AIR)
                : Causes.record(new Event(Level.INFO, "move", NAMES[i] + "_start", Who.entity(me)));
    }

    private static void end(int i, ClientPlayerEntity p, long tick) {
        Event e = new Event(Level.INFO, "move", NAMES[i] + "_end", Who.entity(me)).with("ticks", tick - SINCE[i]).because(Link.Kind.LATER, STARTED[i]);
        if (i == PORTAL) e.with("charge", charge); // at 1 it carries the player over
        if (i == AIR) e.with("least", air);
        if (i == FIRE) e.with("how", p.health <= 0 ? "died" : NOW[0] ? "water" : p.isWet() ? "rain" : "burned_out");
        Causes.record(e);
    }

    /** Only when the player stands in another block, or twice a second. */
    private static void around(ClientPlayerEntity p, long tick) {
        World w = p.world;
        int x = MathHelper.floor(p.x), y = MathHelper.floor(p.y), z = MathHelper.floor(p.z);
        if (known && x == atX && y == atY && z == atZ && tick % LIGHT_EVERY != 0) return;
        if (!w.isPosLoaded(x, y, z)) return;
        String b = known && x == atX && z == atZ ? biome : w.method_1781().getBiome(x, z).name;
        int h = w.getBlockId(x, y, z), s = w.getBrightness(LightType.SKY, x, y, z), l = w.getBrightness(LightType.BLOCK, x, y, z);
        int u = p.onGround || !known ? w.getBlockId(x, MathHelper.floor(p.boundingBox.minY - 0.2), z) : under; // a jump does not change the floor
        atX = x;
        atY = y;
        atZ = z;
        boolean place = !known || u != under || h != head || !java.util.Objects.equals(b, biome);
        if (!place && (s == sky && l == light || tick - told < LIGHT_EVERY)) return;
        Event e = new Event(Level.INFO, "move", "around", Who.entity(p)).with("biome", b).with("under", Who.kind(u)).with("head", Who.kind(h))
                .with("sky", s).with("light", l).with("y", y);
        if (known) {
            if (!java.util.Objects.equals(b, biome)) e.with("wasBiome", biome);
            if (u != under) e.with("wasUnder", Who.kind(under));
            if (h != head) e.with("wasHead", Who.kind(head));
        }
        Causes.record(e);
        known = true;
        told = tick;
        biome = b;
        under = u;
        head = h;
        sky = s;
        light = l;
    }
}
