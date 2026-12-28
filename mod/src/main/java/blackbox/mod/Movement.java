package blackbox.mod;

import blackbox.core.Category;
import blackbox.core.Event;
import blackbox.core.Level;
import blackbox.core.Link;
import blackbox.mod.Causes.Field;
import blackbox.mod.mixin.EntityAccess;
import net.minecraft.block.Block;
import net.minecraft.entity.Entity;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.player.ClientPlayerEntity;
import net.minecraft.util.math.MathHelper;

/** Follows the local player: what changed since the last tick, and which event changed it. */
public final class Movement {
    private static ClientPlayerEntity me;
    private static final double HAIR = 1e-6;
    /** Blocks a tick. Running and jumping on ice stays under half of it. */
    private static final double TOO_FAST = 0.6;
    private static final int PUSH_LASTS = 40;

    // as last seen
    private static double x, y, z, boxX, feet, boxZ, tickX, tickZ;
    private static Entity vehicle;
    private static boolean ground, counting;
    private static float fall;
    private static int fire, air;
    // events since the last tick ended
    private static long jumped, moved, pushed;
    private static String movedHow;
    private static boolean dismounted;
    /** A push from the tick before: mobs and explosions act after the player has moved, so it lifts them a tick later. */
    private static long pushedBefore;
    private static boolean landed;
    // the call of Entity.move that is running, and all of them in this tick
    private static int depth;
    private static double askedX, askedY, askedZ, ranX, ranZ;
    private static boolean shoved;
    private static long lastPush;
    /** Set while the game itself puts the player somewhere. */
    private static String relocating;

    private Movement() {
    }

    public static boolean isMe(Entity e) {
        return e == me && e != null;
    }

    /** Back in the menu: do not hold the world. */
    static void forget() {
        me = null;
        vehicle = null;
        toucher = null;
    }

    static void beginTick(ClientPlayerEntity p) {
        if (p != me) meet(p);
        depth = 0;
        Collisions.beginTick();
        ranX = ranZ = 0;
        compare("between_ticks");
        Damage.compare(p, "between_ticks");
    }

    /** Another player object: a world was opened, or the player died and came back. */
    private static void meet(ClientPlayerEntity p) {
        me = p;
        relocating = null;
        depth = 0;
        lastPush = -PUSH_LASTS;
        Causes.forgetWriters();
        Collisions.meet();
        Damage.meet(p);
        tickX = p.x;
        tickZ = p.z;
        remember();
        seen();
        counting = fall > 0;
        jumped = moved = pushed = pushedBefore = 0;
        landed = false;
    }

    private static void seen() {
        x = me.x;
        y = me.y;
        z = me.z;
        boxX = me.boundingBox.minX;
        feet = me.boundingBox.minY;
        boxZ = me.boundingBox.minZ;
    }

    private static void remember() {
        ground = me.onGround;
        fall = ((EntityAccess) me).blackbox$fallDistance();
        fire = me.fireTicks;
        air = me.air;
        vehicle = me.vehicle;
    }

    private static Event event(Level level, String name) {
        return new Event(level, "move", name, Who.entity(me));
    }

    // ---- during the tick

    /** Start of Entity.move. */
    public static void asked(Entity e, double dx, double dy, double dz) {
        if (!isMe(e) || !Blackbox.live()) return;
        if (depth++ > 0) {
            askedX += dx;
            askedY += dy;
            askedZ += dz;
            return;
        }
        if (moved()) Blackbox.observe(() -> compare("before_move"));
        askedX = dx;
        askedY = dy;
        askedZ = dz;
        shoved = Causes.current() != me;
    }

    /** End of Entity.move. */
    public static void moved(Entity e) {
        if (!isMe(e) || !Blackbox.live() || --depth > 0) return;
        depth = 0;
        double dx = me.x - x, dy = me.boundingBox.minY - feet, dz = me.z - z;
        boolean further = Math.abs(dx) > Math.abs(askedX) + HAIR || Math.abs(dz) > Math.abs(askedZ) + HAIR
                || dy < Math.min(askedY, 0) - HAIR || dy > Math.max(askedY, 0) + me.stepHeight + HAIR;
        if (further) Blackbox.observe(() -> unexplained("in_move"));
        else if (dy < 0 && !me.noClip) {
            int[] floor = missedFloor();
            if (floor != null) Blackbox.observe(() -> fellThrough(floor));
        }
        if (shoved) {
            Blackbox.observe(() -> shoved(dx, dy, dz));
        } else {
            ranX += dx;
            ranZ += dz;
        }
        seen();
    }

    /** End of Entity.setPosition. */
    public static void positionSet(Entity e) {
        // inside move the game sets the same place again when the player dies: the end of move compares
        if (!isMe(e) || relocating != null || depth > 0 || !Blackbox.live()) return;
        if (me.vehicle != null || me.x == x && me.y == y && me.z == z) seen(); // carried, or changed its size on the spot
        else Blackbox.observe(() -> teleport(dismounted ? "dismount" : "unknown")); // UniTweaks lifts the player out of a boat
    }

    // ---- things that should not happen

    private static boolean moved() {
        return me.x != x || me.y != y || me.z != z || me.boundingBox.minX != boxX || me.boundingBox.minY != feet || me.boundingBox.minZ != boxZ;
    }

    /** Everything that moves the player passes through this class, so any other change was written into the fields. */
    private static void compare(String when) {
        if (moved()) unexplained(when);
    }

    private static void unexplained(String when) {
        Event e = event(Level.WARN, "unexplained").with("when", when).with("from", Who.at(x, y, z)).with("to", Who.at(me.x, me.y, me.z))
                .with("dx", me.boundingBox.minX - boxX).with("dy", me.boundingBox.minY - feet).with("dz", me.boundingBox.minZ - boxZ);
        if (when.equals("in_move")) e.with("asked", Who.at(askedX, askedY, askedZ));
        Blackbox.stack(e);
        movedBy(Causes.record(e), "unexplained");
        Blackbox.autosave("jump");
    }

    /** Something other than the player's own tick called move: a piston does. */
    private static void shoved(double dx, double dy, double dz) {
        if (dx == 0 && dy == 0 && dz == 0) return;
        Event e = event(Level.INFO, "shoved").with("dx", dx).with("dy", dy).with("dz", dz);
        Blackbox.stack(e);
        movedBy(Causes.record(e), "shoved");
    }

    /**
     * A full block whose top the feet have just passed on the way down, or null. The game must not let that happen.
     * It resolves the fall before the sideways part, so the footprint is the one from before the move.
     */
    private static int[] missedFloor() {
        double now = me.boundingBox.minY;
        for (int top = MathHelper.floor(feet); top > now + HAIR; top--) {
            for (int bx = MathHelper.floor(boxX + HAIR); bx <= MathHelper.floor(boxX + me.width - HAIR); bx++) {
                for (int bz = MathHelper.floor(boxZ + HAIR); bz <= MathHelper.floor(boxZ + me.width - HAIR); bz++) {
                    if (!me.world.isPosLoaded(bx, top - 1, bz)) continue;
                    Block b = Block.BLOCKS[me.world.getBlockId(bx, top - 1, bz)];
                    if (b != null && b != Block.SOUL_SAND && b.isFullCube() && b.material.blocksMovement()) {
                        return new int[]{bx, top - 1, bz};
                    }
                }
            }
        }
        return null;
    }

    private static void fellThrough(int[] floor) {
        // a full block is 1 high; anything else means that somebody is changing its bounds right now
        double height = Block.BLOCKS[me.world.getBlockId(floor[0], floor[1], floor[2])].maxY;
        Event e = event(Level.WARN, "fell_through").with("block", Who.block(me.world, floor[0], floor[1], floor[2])).with("height", height).with("from", feet).with("to", me.boundingBox.minY).with("asked", askedY);
        Blackbox.stack(e);
        movedBy(Causes.record(e), "fell_through");
        Blackbox.autosave("jump");
    }

    private static void speed() {
        double ran = Math.hypot(ranX, ranZ);
        if (ran <= TOO_FAST || me.vehicle != null || Blackbox.recorder().tick() - lastPush < PUSH_LASTS) return;
        Event e = event(Level.WARN, "too_fast").with("ran", ran).with("allowed", TOO_FAST).with("dx", ranX).with("dz", ranZ);
        Causes.record(Causes.read(e, Field.VELOCITY));
        Blackbox.autosave("jump");
    }

    // ---- things that happen

    private static void teleport(String how) {
        boolean known = !how.equals("unknown");
        ClientPlayerEntity now = Blackbox.game().player;
        Event e = event(known ? Level.INFO : Level.WARN, "teleport").with("how", how).with("from", Who.at(x, y, z))
                .with("to", Who.at(now.x, now.y, now.z));
        if (!known) Blackbox.stack(e);
        long id = Causes.record(e);
        if (now != me) meet(now);
        movedBy(id, "teleport");
        if (!known) Blackbox.autosave("jump");
    }

    private static void movedBy(long id, String how) {
        moved = id;
        movedHow = how;
        Causes.wrote(Field.POSITION, id);
        seen();
    }

    /** The game is about to put the player somewhere for this reason. Returns what to give back to {@link #relocated}. */
    public static String relocate(String how) {
        String outer = relocating;
        if (outer == null) relocating = how;
        return outer;
    }

    public static void relocated(String outer) {
        if (outer != null) return;
        String how = relocating;
        relocating = null;
        Blackbox.observe(() -> {
            ClientPlayerEntity now = Blackbox.game().player;
            if (now == null || me == null || how == null) return;
            if (now.vehicle != vehicle) mounted();
            else if (now != me || now.x != x || now.y != y || now.z != z) teleport(how);
        });
    }

    private static void mounted() {
        Entity left = vehicle;
        vehicle = me.vehicle;
        dismounted = vehicle == null;
        movedBy(Causes.record(event(Level.INFO, vehicle == null ? "dismount" : "mount")
                .with("vehicle", Who.entity(vehicle == null ? left : vehicle)).with("to", Who.at(me.x, me.y, me.z))), "mounted");
    }

    public static void jumped(LivingEntity who) {
        if (isMe(who)) Blackbox.observe(() -> {
            Event e = event(Level.INFO, "jump").because(Link.Kind.INPUT, Inputs.pressed(Blackbox.game().options.jumpKey.code));
            jumped = Causes.record(e);
            Inputs.jumped = true;
            Causes.wrote(Field.VELOCITY, jumped);
        });
    }

    public static void knockedBack(LivingEntity who, Entity by) {
        if (isMe(who)) Blackbox.observe(() -> pushed(Causes.record(event(Level.INFO, "knockback").with("by", Who.entity(by))
                .with("vx", me.velocityX).with("vy", me.velocityY).with("vz", me.velocityZ))));
        else if (Blackbox.wants(Category.MOVE, Level.DEBUG, who)) Blackbox.observe(() -> Causes.record(new Event(Level.DEBUG, "move", "knockback", Who.entity(who))
                .with("by", Who.entity(by)).with("vx", who.velocityX).with("vy", who.velocityY).with("vz", who.velocityZ)));
    }

    static void pushed(long event) {
        pushed = event;
        lastPush = Blackbox.recorder().tick();
        Causes.wrote(Field.VELOCITY, event);
    }

    // ---- small pushes, which go on for as long as somebody stands too close or the water runs

    private static final int STILL = 10, TELL_EVERY = 20;
    private static Entity toucher;
    /** Who pushed last, and when. */
    private static String nudger;
    private static long nudgedAt = -STILL;

    private static final class Nudges {
        long at, times;
        double x, y, z;
    }

    /** Apart for everybody who pushes: two pigs take turns in every tick, and each turn would be a new row. */
    private static final java.util.Map<String, Nudges> NUDGES = new java.util.HashMap<>();

    /** One of them runs into the other; nobody any more when they are null. */
    public static void touches(Entity a, Entity b) {
        toucher = isMe(a) ? b : isMe(b) ? a : null;
    }

    /** Entity.addVelocity of the player. */
    public static void nudged(double x, double y, double z) {
        if (!Blackbox.live() || x == 0 && y == 0 && z == 0) return;
        Entity by = toucher != null ? toucher : isMe(Causes.current()) ? null : Causes.current();
        nudge(by == null ? "unknown" : Who.entity(by), x, y, z, 0);
    }

    /** What the water has added to the speed that the player had before. */
    public static void flows(double x, double y, double z) {
        x = me.velocityX - x;
        y = me.velocityY - y;
        z = me.velocityZ - z;
        if (!Blackbox.live() || x == 0 && y == 0 && z == 0) return;
        nudge("water", x, y, z, BlockChanges.last(MathHelper.floor(me.x), MathHelper.floor(me.boundingBox.minY + HAIR), MathHelper.floor(me.z)));
    }

    /** The first push of a row is an event, and then one in a second with the sum of them. */
    private static void nudge(String by, double x, double y, double z, long block) {
        long tick = Blackbox.recorder().tick();
        if (tick != nudgedAt) NUDGES.values().removeIf(n -> tick - n.at >= STILL);
        nudgedAt = tick;
        nudger = by;
        Nudges n = NUDGES.computeIfAbsent(by, k -> new Nudges());
        n.at = tick;
        n.x += x;
        n.y += y;
        n.z += z;
        if (n.times++ % TELL_EVERY != 0) return;
        Blackbox.observe(() -> {
            Event e = event(Level.INFO, "push").with("by", by).with("vx", n.x).with("vy", n.y).with("vz", n.z);
            if (n.times > 1) e.with("times", n.times);
            Causes.wrote(Field.VELOCITY, Causes.record(e.because(Link.Kind.STATE, block, "block")));
        });
    }

    /** Returns a mark for {@link Causes#leave}. A mob's landing is recorded only when it hurts. */
    public static int landing(LivingEntity who, float distance) {
        int[] mark = {-1};
        Blackbox.observe(() -> {
            if (!isMe(who)) {
                mark[0] = Causes.lazy(() -> land(who, distance));
                return;
            }
            Event e = Causes.read(land(who, distance).with("feetY", who.boundingBox.minY), Field.FALL);
            // moved in mid-air: the height comes from there too
            if (Causes.last(Field.POSITION) > Causes.last(Field.FALL)) Causes.read(e, Field.POSITION);
            long id = Causes.record(e);
            landed = true;
            Causes.wrote(Field.GROUND, id);
            Causes.wrote(Field.FALL, id);
            mark[0] = Causes.event(id);
        });
        return mark[0];
    }

    private static Event land(LivingEntity who, float distance) {
        return new Event(Level.INFO, "move", "land", Who.entity(who)).with("fall", distance).with("on", under(who));
    }

    private static String under(Entity e) {
        return Who.block(e.world, MathHelper.floor(e.x), MathHelper.floor(e.boundingBox.minY - 0.2), MathHelper.floor(e.z));
    }

    // ---- end of the tick: compare with the end of the one before

    static void endTick(ClientPlayerEntity p) {
        if (p != me) meet(p);
        if (p.vehicle != vehicle) mounted(); // the boat broke, nobody called setVehicle
        compare("end_of_tick");
        Damage.compare(p, "in_tick");
        speed();
        ground();
        falling();
        long burned = Damage.takeBurned();
        if (fire <= 0 && p.fireTicks > 0) {
            Causes.wrote(Field.FIRE, Causes.record(event(Level.INFO, "fire_start").with("ticks", p.fireTicks)
                    .because(Link.Kind.LATER, burned)));
        }
        if (air >= 300 && p.air < 300) {
            Causes.wrote(Field.AIR, Causes.record(event(Level.INFO, "air_start")));
        }
        remember();
        seen();
        tickX = x;
        tickZ = z;
        pushedBefore = pushed;
        jumped = moved = pushed = 0;
        landed = dismounted = false;
    }

    private static void ground() {
        if (ground == me.onGround) return;
        if (me.onGround) {
            if (!landed) Causes.wrote(Field.GROUND, 0); // climbed or swam down: not an event
            return;
        }
        long push = pushed != 0 ? pushed : pushedBefore;
        double sideways = Math.hypot(me.x - tickX, me.z - tickZ);
        String how = jumped != 0 ? "jump" : me.vehicle != null ? "mounted" : moved != 0 ? movedHow
                : ((EntityAccess) me).blackbox$inWater() ? "water" : me.isOnLadder() ? "ladder"
                : push != 0 ? "pushed" : sideways > 0 ? "walked_off" : "floor_gone";
        Event e = event(Level.INFO, "left_ground").with("how", how).with("feetY", me.boundingBox.minY).with("under", under(me));
        if (jumped != 0) e.because(Link.Kind.CALL, jumped);
        else if (moved != 0) Causes.read(e, Field.POSITION);
        else if (push != 0) Causes.read(e, Field.VELOCITY);
        else if (how.equals("floor_gone") || how.equals("walked_off")) {
            long gone = BlockChanges.lastUnder(me);
            if (gone != 0) e.because(Link.Kind.STATE, gone, "block");
            if (Blackbox.recorder().tick() - nudgedAt < STILL) Causes.read(e.with("pushed", nudger), Field.VELOCITY);
        }
        Causes.wrote(Field.GROUND, Causes.record(e));
    }

    /**
     * On a ladder and in water the game clears the counter every tick and then adds this tick's drop, so it is
     * "counting" only outside of them.
     */
    private static void falling() {
        float now = ((EntityAccess) me).blackbox$fallDistance();
        boolean wet = ((EntityAccess) me).blackbox$inWater(), ladder = me.isOnLadder();
        if (landed) counting = false;
        else if (counting && now < fall) {
            counting = false;
            Causes.wrote(Field.FALL, Causes.record(event(Level.INFO, "fall_reset")
                    .with("how", wet ? "water" : ladder ? "ladder" : me.vehicle != null ? "mounted" : "unknown").with("was", fall).with("fall", now)));
        }
        if (!counting && now > 0 && !wet && !ladder) {
            counting = true;
            Causes.wrote(Field.FALL, Causes.record(Causes.read(event(Level.INFO, "fall_start").with("fall", now)
                    .with("feetY", me.boundingBox.minY), Field.GROUND)));
        }
    }
}
