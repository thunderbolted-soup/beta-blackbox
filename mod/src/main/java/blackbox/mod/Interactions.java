package blackbox.mod;

import blackbox.core.Category;
import blackbox.core.Event;
import blackbox.core.Level;
import blackbox.core.Link;
import net.minecraft.block.Block;
import net.minecraft.client.Minecraft;
import net.minecraft.entity.Entity;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.entity.player.SleepAttemptResult;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.util.hit.HitResult;
import net.minecraft.util.hit.HitResultType;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.Vec3i;
import net.minecraft.world.World;
import org.lwjgl.input.Mouse;

import java.util.function.Consumer;

/** What the player does to blocks and entities, and what came of it. */
public final class Interactions {
    private static final String[] SIDES = {"bottom", "top", "north", "south", "west", "east"};

    private Interactions() {
    }

    static Event mine(String name) {
        return new Event(Level.INFO, "interact", name, Who.entity(Blackbox.game().player));
    }

    private static String side(int side) {
        return side >= 0 && side < SIDES.length ? SIDES[side] : String.valueOf(side);
    }

    private static String hand() {
        return Who.stack(Blackbox.game().player.inventory.getSelectedItem());
    }

    /** An action in progress: what happens until it ends is caused by it. */
    public static final class Doing {
        private final Causes.Open open;
        /** Events with a greater number happened inside. */
        private final long first;

        private Doing(Causes.Open open) {
            this.open = open;
            this.first = open.event.id;
        }

        private boolean somethingHappened() {
            return Blackbox.recorder().next() > first + 1;
        }
    }

    interface Start {
        Event event();
    }

    /** Null when nothing is being recorded. The caller gives it back to {@link #end} whatever happens. */
    static Doing begin(Start start) {
        Doing[] d = {null};
        Blackbox.observe(() -> {
            Event e = start.event();
            if (e == null) return;
            Inventories.check(null);
            d[0] = new Doing(Causes.open(e));
        });
        return d[0];
    }

    static void end(Doing d, String how, Consumer<Event> outcome) {
        if (d != null) Blackbox.observe(() -> {
            Inventories.check(how);
            outcome.accept(d.open.event);
            Causes.close(d.open);
        });
    }

    // ---- clicks

    public static Doing useBlock(PlayerEntity who, int x, int y, int z, int side) {
        return !Movement.isMe(who) ? null : begin(() -> mine("use_block").with("target", Who.block(who.world, x, y, z)).with("side", side(side)).with("hand", hand()));
    }

    /** The block itself answered, or the item did. The item gets its turn only when the block does not want it. */
    public static void usedBlock(Doing d, boolean block, boolean done) {
        end(d, "use", e -> e.with("result", block ? "block" : done ? "item" : "nothing"));
    }

    public static Doing useItem(PlayerEntity who) {
        return !Movement.isMe(who) ? null : begin(() -> mine("use_item").with("hand", hand()));
    }

    public static void usedItem(Doing d, boolean changed) {
        end(d, "use", e -> e.with("result", changed || d.somethingHappened() ? "used" : "nothing"));
    }

    public static Doing useEntity(PlayerEntity who, Entity target) {
        return !Movement.isMe(who) ? null : begin(() -> mine("use_entity").with("target", Who.entity(target)).with("hand", hand())
                .with("dist", who.getDistance(target)));
    }

    public static void usedEntity(Doing d, PlayerEntity who, Entity target) {
        end(d, "use", e -> e.with("result", who.vehicle == target ? "mounted" : d.somethingHappened() ? "used" : "nothing"));
    }

    public static Doing attack(PlayerEntity who, Entity target) {
        return !Movement.isMe(who) ? null : begin(() -> {
            Event e = mine("attack").with("target", Who.entity(target)).with("hand", hand()).with("dist", who.getDistance(target));
            return target instanceof LivingEntity ? e.with("hpBefore", ((LivingEntity) target).health) : e;
        });
    }

    public static void attacked(Doing d, Entity target) {
        end(d, "attack", e -> {
            Object before = e.fields.get("hpBefore");
            if (before == null) e.with("result", target.dead ? "destroyed" : d.somethingHappened() ? "hit" : "nothing");
            else e.with("hp", ((LivingEntity) target).health).with("result", ((LivingEntity) target).health < (Long) before ? "hit" : "no_damage");
        });
    }

    public static Doing hitBlock(int x, int y, int z, int side) {
        return begin(() -> mine("hit_block").with("target", Who.block(Blackbox.game().world, x, y, z)).with("side", side(side)).with("hand", hand()));
    }

    public static void hitBlockDone(Doing d) {
        end(d, "attack", e -> {
            e.with("result", brokeAt == d.first ? "broke_at_once" : d.somethingHappened() ? "answered" : "touched");
            lastHit = d.first;
        });
    }

    // ---- breaking

    private static boolean breaking;
    private static int breakX, breakY, breakZ, breakTicks;
    private static long breakStart, lastHit, brokeAt;
    private static float breakProgress;

    /** One tick of a held button on a block. */
    public static void dug(int x, int y, int z, float progress) {
        if (!breaking && progress <= 0) return;
        if (breaking && x == breakX && y == breakY && z == breakZ && progress >= breakProgress) {
            if (progress > breakProgress) breakTicks++;
            breakProgress = progress;
            return;
        }
        Blackbox.observe(() -> {
            stopped("aim_moved");
            if (progress <= 0) return;
            breaking = true;
            breakX = x;
            breakY = y;
            breakZ = z;
            breakTicks = 1;
            breakProgress = progress;
            breakStart = Causes.record(mine("break_start").with("target", Who.block(Blackbox.game().world, x, y, z)).with("hand", hand())
                    .with("needTicks", (int) Math.ceil(1 / progress - 1e-4)).because(Link.Kind.INPUT, lastHit));
        });
    }

    /** The button is up, or there is no block under the crosshair. The game says so every tick. */
    public static void cancelled() {
        if (breaking) Blackbox.observe(() -> stopped(Blackbox.game().currentScreen != null ? "screen_opened" : Mouse.isButtonDown(0) ? "aim_lost" : "released"));
    }

    private static void stopped(String why) {
        if (!breaking) return;
        breaking = false;
        Causes.record(mine("break_stop").with("target", Who.block(Blackbox.game().world, breakX, breakY, breakZ)).with("why", why)
                .with("ticks", breakTicks).with("progress", breakProgress).because(Link.Kind.LATER, breakStart));
    }

    public static Doing breakBlock(int x, int y, int z) {
        return begin(() -> {
            Minecraft mc = Blackbox.game();
            Block block = Block.BLOCKS[mc.world.getBlockId(x, y, z)];
            Event e = mine("break_done").with("target", Who.block(mc.world, x, y, z)).with("hand", hand())
                    .with("rightTool", block != null && mc.player.canHarvest(block));
            if (breaking) e.with("ticks", breakTicks + 1).because(Link.Kind.LATER, breakStart);
            brokeAt = Causes.now();
            breaking = false;
            return e;
        });
    }

    public static void brokeBlock(Doing d, boolean done) {
        end(d, "mine", e -> e.with("result", done ? "broken" : "refused"));
    }

    // ---- tools

    /** A tool wears out in the hand of the player. The wear itself is a change of its cell. */
    public static void toolBroke(ItemStack stack, Entity owner) {
        if (Movement.isMe(owner)) Blackbox.observe(() -> Causes.record(mine("tool_broke").with("item", Who.stack(stack.itemId, 1, 0))));
    }

    // ---- bed

    private static final long PATIENCE = 30 * 20;
    private static final StringBuilder REFUSALS = new StringBuilder();
    private static int tries, bedX, bedY, bedZ;
    private static long firstTry, firstTryNanos, lastTry, sleptAt, sleptTick;
    private static String sleepAnswer, sleepWhy;
    private static long lastPress, pressShift = Long.MAX_VALUE;

    /** Milliseconds between the press of the button and now, or -1: a held button presses itself. */
    private static double waitedInQueue() {
        long press = Mouse.getEventNanoseconds();
        if (press == lastPress || press == 0 || Mouse.getEventButton() != 1 || !Mouse.getEventButtonState()) return -1;
        clock();
        lastPress = press;
        return (System.nanoTime() - press - pressShift) / 1e6;
    }

    /** The clock of the window system starts elsewhere: the quickest event ever seen counts as no delay. */
    static void clock() {
        long at = Mouse.getEventNanoseconds();
        if (at != 0) pressShift = Math.min(pressShift, System.nanoTime() - at);
    }

    public static Doing useBed(World world, int x, int y, int z, PlayerEntity who) {
        if (!Movement.isMe(who)) return null;
        sleepAnswer = null;
        sleepWhy = "";
        return begin(() -> {
            long tick = Blackbox.recorder().tick();
            boolean again = tries > 0 && tick - lastTry < PATIENCE && Math.abs(x - bedX) + Math.abs(z - bedZ) <= 1 && y == bedY;
            if (!again) {
                tries = 0;
                REFUSALS.setLength(0);
                firstTry = tick;
                firstTryNanos = System.nanoTime();
            }
            bedX = x;
            bedY = y;
            bedZ = z;
            lastTry = tick;
            tries++;
            double queue = waitedInQueue();
            Event e = mine("bed").with("target", Who.block(world, x, y, z)).with("time", world.getTime() % 24000).with("dark", world.ambientDarkness);
            if (queue >= 0) e.with("queueMs", Math.round(queue * 10) / 10.0);
            return e;
        });
    }

    /** What the game answered, with the numbers it looked at. The message on the screen exists only for the day. */
    public static void sleepAnswered(PlayerEntity who, double dx, double dy, double dz, SleepAttemptResult answer) {
        if (!Movement.isMe(who) || answer == null) return;
        sleepAnswer = answer.name();
        if (answer == SleepAttemptResult.TOO_FAR_AWAY) {
            sleepWhy = String.format(java.util.Locale.ROOT, "dx=%.2f/3 dy=%.2f/2 dz=%.2f/3 from the corner of the pillow", Math.abs(dx), Math.abs(dy), Math.abs(dz));
        }
    }

    public static void usedBed(Doing d, World world, int x, int y, int z, PlayerEntity who) {
        end(d, "use", e -> {
            String result = sleepAnswer == null ? (!world.dimension.hasWorldSpawn() ? "exploded" : world.getBlockId(x, y, z) != Block.BED.id ? "half_bed"
                    : who.isSleeping() ? "already_sleeping" : "occupied_or_mod")
                    : switch (sleepAnswer) {
                        case "OK" -> "slept";
                        case "NOT_POSSIBLE_NOW" -> "day";
                        case "NOT_POSSIBLE_HERE" -> "nether";
                        case "TOO_FAR_AWAY" -> "too_far";
                        default -> who.isSleeping() ? "already_sleeping" : "dead_or_busy";
                    };
            e.with("result", result);
            if (!sleepWhy.isEmpty()) e.with("why", sleepWhy);
            if (result.equals("day")) e.with("why", "dark=" + world.ambientDarkness + " needs 4");
            e.with("tries", tries);
            if (tries > 1) {
                e.with("waitedTicks", Blackbox.recorder().tick() - firstTry).with("waitedMs", (System.nanoTime() - firstTryNanos) / 1_000_000).with("before", REFUSALS.toString());
            }
            if (result.equals("slept")) {
                tries = 0;
                sleptAt = d.first;
                sleptTick = Blackbox.recorder().tick();
            } else {
                REFUSALS.append(REFUSALS.length() == 0 ? "" : "+").append(result);
                if (REFUSALS.length() > 200) REFUSALS.setLength(200);
            }
        });
    }

    public static Doing wake(PlayerEntity who, boolean setSpawn) {
        if (!Movement.isMe(who) || !who.isSleeping()) return null;
        return begin(() -> {
            Event e = mine("wake").with("how", setSpawn ? "morning" : "disturbed").with("time", who.world.getTime() % 24000)
                    .because(Link.Kind.LATER, sleptAt);
            if (sleptAt != 0) e.with("sleptTicks", Blackbox.recorder().tick() - sleptTick);
            if (!setSpawn) Blackbox.stack(e);
            sleptAt = 0;
            return e;
        });
    }

    /** The event of going to bed, or 0. */
    static long asleep() {
        return sleptAt;
    }

    public static void woke(Doing d) {
        end(d, "wake", e -> {
        });
    }

    // ---- the point of return

    private static boolean respawning;

    private static String at(Vec3i p) {
        return p == null ? "none" : "(" + p.x + "," + p.y + "," + p.z + ")";
    }

    private static boolean same(Vec3i a, Vec3i b) {
        return a == b || a != null && b != null && a.x == b.x && a.y == b.y && a.z == b.z;
    }

    public static void spawnPoint(PlayerEntity who, Vec3i was, Vec3i now) {
        if (respawning || !Movement.isMe(who) || same(was, now)) return;
        Blackbox.observe(() -> Causes.record(mine("spawn_point").with("did", now == null ? "forgotten" : "set").with("at", at(now)).with("was", at(was))));
    }

    /** The player comes back: the bed is looked for, and the point is copied to a new player object. */
    public static void returning(boolean begins) {
        respawning = begins;
    }

    public static void returned(World world, Vec3i bed, Vec3i place) {
        Blackbox.observe(() -> {
            Event e = mine("spawn_point").with("did", place == null ? "lost" : "used").with("at", at(bed));
            if (place == null) e.with("why", world.getBlockId(bed.x, bed.y, bed.z) != Block.BED.id ? "no_bed" : "no_room");
            else e.with("to", at(place));
            Causes.record(e);
        });
    }

    // ---- blocks and items with a story of their own

    static Event block(Level level, String category, String name, World world, int x, int y, int z) {
        return new Event(level, category, name, Who.block(world, x, y, z));
    }

    public static Doing dispense(World world, int x, int y, int z) {
        return begin(() -> block(Level.INFO, "interact", "dispense", world, x, y, z));
    }

    public static void dispensed(Doing d, ItemStack out) {
        end(d, "dispense", e -> e.with("item", Who.stack(out)).with("result", out == null ? "empty" : out.itemId == Item.ARROW.id || out.itemId == Item.EGG.id
                || out.itemId == Item.SNOWBALL.id ? "shot" : "dropped"));
    }

    public static Doing jukebox(World world, int x, int y, int z, String did, int disc) {
        return disc == 0 ? null : begin(() -> block(Level.INFO, "interact", "jukebox", world, x, y, z).with("did", did).with("disc", Who.stack(disc, 1, 0)));
    }

    /** Covered from above it changes its note and stays silent, and the game says nothing about it. */
    public static Doing note(World world, int x, int y, int z, int note) {
        return begin(() -> {
            int above = world.getBlockId(x, y + 1, z);
            boolean free = above == 0 || Block.BLOCKS[above] == null || Block.BLOCKS[above].material == net.minecraft.block.material.Material.AIR;
            Event e = block(Level.INFO, "interact", "note", world, x, y, z).with("note", note).with("under", Who.block(world, x, y - 1, z)).with("plays", free);
            return free ? e : e.with("why", "covered by " + Who.block(world, x, y + 1, z));
        });
    }

    public static void done(Doing d) {
        end(d, "use", e -> {
        });
    }

    public static Doing cake(World world, int x, int y, int z, PlayerEntity who) {
        return !Movement.isMe(who) ? null : begin(() -> mine("cake").with("target", Who.block(world, x, y, z)).with("hpBefore", who.health));
    }

    public static void ateCake(Doing d, World world, int x, int y, int z, PlayerEntity who, int before) {
        end(d, "use", e -> {
            boolean gone = world.getBlockId(x, y, z) != Block.CAKE.id;
            e.with("hp", who.health).with("result", gone || world.getBlockMeta(x, y, z) != before ? "ate" : "not_hungry").with("left", gone ? 0 : 6 - world.getBlockMeta(x, y, z));
        });
    }

    public static Doing bucket(PlayerEntity who, ItemStack stack) {
        return !Movement.isMe(who) ? null : begin(() -> mine("bucket").with("with", Who.stack(stack)));
    }

    public static void usedBucket(Doing d, ItemStack before, ItemStack after) {
        end(d, "use", e -> e.with("result", after == before || after == null ? "nothing" : after.itemId == Item.BUCKET.id ? "emptied" : "filled").with("now", Who.stack(after)));
    }

    /** The place it was made at is its middle for ever. */
    public static void map(ItemStack stack, PlayerEntity who) {
        if (Movement.isMe(who)) Blackbox.observe(() -> Causes.record(mine("map").with("did", "made").with("map", stack.getDamage())
                .with("center", "(" + MathHelper.floor(who.x) + "," + MathHelper.floor(who.z) + ")")));
    }

    /** The words stay out of the recording: people write names on signs. */
    public static void sign(net.minecraft.block.entity.SignBlockEntity sign) {
        Blackbox.observe(() -> {
            int lines = 0, letters = 0;
            for (String s : sign.texts) {
                if (!s.isEmpty()) lines++;
                letters += s.length();
            }
            Causes.record(mine("sign").with("sign", Who.block(sign)).with("lines", lines).with("letters", letters));
        });
    }

    public static Doing painting(Entity painting, String did, Entity by) {
        return begin(() -> new Event(Level.INFO, "interact", "painting", Who.entity(painting)).with("did", did)
                .with("motive", ((net.minecraft.entity.decoration.painting.PaintingEntity) painting).variant.id).with("at", Who.at(painting.x, painting.y, painting.z)).with("by", Who.entity(by)));
    }

    // ---- pistons and block ticks, so that what they do has a cause

    /** Always recorded, for it can push the player. */
    public static Doing piston(World world, int x, int y, int z, int action, int facing) {
        long around = BlockChanges.root(Causes.now());
        Doing d = begin(() -> block(Level.DEBUG, "world", "piston", world, x, y, z).with("did", action == 0 ? "push" : "pull").with("to", side(facing)));
        if (d != null) BlockChanges.detail(d.open.event.id, around);
        return d;
    }

    private static World tickWorld;
    private static int tickX, tickY, tickZ;
    private static final java.util.function.Supplier<Event> RANDOM_TICK = () -> block(Level.DEBUG, "world", "random_tick", tickWorld, tickX, tickY, tickZ);

    /** Whether it is this block whose time came by chance. */
    static boolean isTicked(int x, int y, int z) {
        return tickX == x && tickY == y && tickZ == z;
    }

    /** Thousands of times a tick: allocates nothing, and the event is made only when the block did something of note. */
    public static int randomTick(World world, int x, int y, int z) {
        if (!Blackbox.live()) return -1;
        tickWorld = world;
        tickX = x;
        tickY = y;
        tickZ = z;
        if (!Blackbox.wants(Category.WORLD, Level.TRACE, x, y, z)) return Causes.lazy(RANDOM_TICK);
        int[] mark = {-1};
        Blackbox.observe(() -> mark[0] = Causes.event(Causes.record(block(Level.TRACE, "world", "random_tick", world, x, y, z))));
        return mark[0];
    }

    private static int plate = -1;

    public static void plate(World world, int x, int y, int z, boolean down) {
        Blackbox.observe(() -> {
            plateLeft();
            Entity by = Causes.current();
            plate = Causes.event(Causes.record(block(Level.DEBUG, "interact", "plate", world, x, y, z).with("did", down ? "pressed" : "released").with("by", down ? Who.entity(by) : "nobody")));
        });
    }

    public static void plateLeft() {
        if (plate >= 0) Causes.leave(plate);
        plate = -1;
    }

    // ---- touching: once per meeting, not every tick of it

    private static final long[] MET = new long[1024], MET_AT = new long[1024];
    private static final int APART = 20;

    private static boolean firstTouch(long key) {
        long mixed = key * 0x9E3779B97F4A7C15L;
        int at = (int) (mixed >>> 54);
        long now = Blackbox.recorder().tick();
        boolean first = MET[at] != key || now - MET_AT[at] > APART;
        MET[at] = key;
        MET_AT[at] = now;
        return first;
    }

    public static void bumped(Entity a, Entity b) {
        if (!Blackbox.wants(Category.INTERACT, Level.DEBUG, a) || !firstTouch((long) Math.min(a.id, b.id) << 32 | Math.max(a.id, b.id))) return;
        Blackbox.observe(() -> Causes.record(new Event(Level.DEBUG, "interact", "bump", Who.entity(b)).with("into", Who.entity(a))));
    }

    public static void mounted(Entity who, Entity on) {
        if (Movement.isMe(who) || !Blackbox.wants(Category.INTERACT, Level.DEBUG, who)) return; // the player's own is move.mount
        Blackbox.observe(() -> Causes.record(new Event(Level.DEBUG, "interact", on == null ? "dismount" : "mount", Who.entity(who)).with("vehicle", Who.entity(on))));
    }

    public static void touched(String what, World world, int x, int y, int z, Entity who) {
        if (!Blackbox.wants(Category.INTERACT, Level.DEBUG, who) || !firstTouch((long) who.id << 32 | what.hashCode() & 0xFFFFFFFFL)) return;
        Blackbox.observe(() -> Causes.record(new Event(Level.DEBUG, "interact", what, Who.entity(who)).with("block", Who.block(world, x, y, z))));
    }

    private static int trampling = -1;

    /** Returns what to give back to {@link BlockChanges#acted}. */
    public static String trampled(World world, int x, int y, int z, Entity who) {
        Blackbox.observe(() -> trampling = Causes.event(Causes.record(new Event(Level.DEBUG, "interact", "trampled", Who.entity(who)).with("block", Who.block(world, x, y, z))
                .with("above", Who.block(world, x, y + 1, z)))));
        return BlockChanges.acts(Movement.isMe(who) ? BlockChanges.me() : null);
    }

    public static void trampledDone() {
        if (trampling >= 0) Causes.leave(trampling);
        trampling = -1;
    }

    // ---- fishing

    private static String caught;

    public static Doing rod(PlayerEntity who) {
        if (!Movement.isMe(who)) return null;
        boolean out = who.fishHook != null;
        caught = "nothing";
        return begin(() -> mine(out ? "fish_reel" : "fish_cast").with("hand", hand()).with("hook", Who.entity(who.fishHook)));
    }

    public static void rodUsed(Doing d, PlayerEntity who) {
        end(d, "use", e -> {
            if (e.name.equals("fish_reel")) e.with("result", caught);
            else e.with("hook", Who.entity(who.fishHook));
        });
    }

    /** The number is the wear of the rod, and the only thing the game tells: 3 an entity, 1 a fish, 2 the ground. */
    public static void reeled(PlayerEntity owner, int code, Entity hooked) {
        if (Movement.isMe(owner)) caught = switch (code) {
            case 1 -> "fish";
            case 2 -> "stuck_in_a_block";
            case 3 -> Who.entity(hooked);
            default -> "nothing";
        };
    }

    public static void bite(Entity hook, int ticks) {
        Blackbox.observe(() -> Causes.record(mine("fish_bite").with("hook", Who.entity(hook)).with("ticks", ticks)));
    }

    public static void missed(Entity hook) {
        Blackbox.observe(() -> Causes.record(mine("fish_missed").with("hook", Who.entity(hook))));
    }

    public static void lineLost(Entity hook, PlayerEntity owner) {
        if (Movement.isMe(owner)) Blackbox.observe(() -> Causes.record(mine("fish_lost").with("hook", Who.entity(hook)).with("why", !owner.isAlive() ? "dead"
                : owner.getHand() == null || owner.getHand().getItem() != Item.FISHING_ROD ? "rod_put_away" : hook.getSquaredDistance(owner) > 1024 ? "too_far" : "lay_too_long")));
    }

    // ---- crosshair

    private static Entity aimEntity;
    private static int aimX, aimY, aimZ, aimSide = -1;

    static void endTick(Minecraft mc) {
        clock();
        HitResult hit = mc.crosshairTarget;
        boolean entity = hit != null && hit.type == HitResultType.ENTITY;
        int side = hit == null || entity ? -1 : hit.side;
        if (entity ? hit.entity == aimEntity : aimEntity == null && side == aimSide && (side < 0 || hit.blockX == aimX && hit.blockY == aimY && hit.blockZ == aimZ)) return;
        aimEntity = entity ? hit.entity : null;
        aimSide = side;
        if (side >= 0) {
            aimX = hit.blockX;
            aimY = hit.blockY;
            aimZ = hit.blockZ;
        }
        if (!Blackbox.wants(Category.INTERACT, Level.DEBUG, mc.player)) return;
        Event e = new Event(Level.DEBUG, "interact", "aim", Who.entity(mc.player));
        if (hit == null) e.with("target", "none");
        else {
            e.with("target", entity ? Who.entity(hit.entity) : Who.block(mc.world, aimX, aimY, aimZ));
            if (side >= 0) e.with("side", side(side));
            if (hit.pos != null) e.with("dist", Math.sqrt(mc.player.getSquaredDistance(hit.pos.x, hit.pos.y, hit.pos.z)));
        }
        Causes.record(e);
    }

    static void beginTick() {
        plate = trampling = -1;
    }

    static void forget() {
        breaking = respawning = false;
        tries = 0;
        sleptAt = lastHit = 0;
        aimEntity = null;
        aimSide = -1;
        tickWorld = null;
        java.util.Arrays.fill(MET, 0);
    }
}
