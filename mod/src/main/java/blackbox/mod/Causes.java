package blackbox.mod;

import blackbox.core.Category;
import blackbox.core.Event;
import blackbox.core.Level;
import blackbox.core.Link;
import blackbox.core.Scopes;
import net.minecraft.entity.Entity;

import java.util.Arrays;
import java.util.function.Supplier;

/** Links events of the game thread to what caused them, see docs/adr/0013. */
public final class Causes {
    /** Values of the player whose last writer is remembered. */
    enum Field { POSITION, VELOCITY, HEALTH, FALL, GROUND, FIRE, AIR }

    /** An event whose outcome is known only after everything inside it has happened. */
    static final class Open {
        final Event event;
        private final int mark;

        private Open(Event event, int mark) {
            this.event = event;
            this.mark = mark;
        }
    }

    private static final Scopes SCOPES = new Scopes(e -> Movement.isMe((Entity) e) ? null : Who.entity((Entity) e), Causes::write);
    private static final long[] LAST = new long[Field.values().length];

    private Causes() {
    }

    // ---- scopes: every enter returns a mark for leave

    static void beginTick() {
        SCOPES.leave(0);
    }

    public static int entity(Entity e) {
        return Blackbox.live() ? SCOPES.entity(e, ((Born) e).blackbox$born()) : -1;
    }

    public static int event(long id) {
        return id != 0 && Blackbox.watching() ? SCOPES.event(id) : -1;
    }

    /** Inside what this event has put off until now. */
    static int later(long id) {
        return id != 0 && Blackbox.watching() ? SCOPES.deferred(id) : -1;
    }

    /** A block tick put off by the event it remembers. */
    public static int deferred(Object scheduled) {
        long id = ((Born) scheduled).blackbox$born();
        return id != 0 && Blackbox.live() ? SCOPES.deferred(id) : -1;
    }

    static int lazy(Supplier<Event> event) {
        return SCOPES.lazy(event);
    }

    /** The entity being calculated right now, or null. */
    static Entity current() {
        return (Entity) SCOPES.entity();
    }

    public static void leave(int mark) {
        if (mark >= 0) SCOPES.leave(mark);
    }

    public static long now() {
        return Blackbox.live() ? SCOPES.now() : 0;
    }

    /** The same in the menus: what other hooks remember on things of the world must not lead there. */
    static long nowInMenus() {
        return Blackbox.watching() ? SCOPES.now() : 0;
    }

    // ---- events

    static long record(Event e) {
        SCOPES.link(e);
        return write(e);
    }

    /**
     * For detail that is dear to make: the event is made only when its level is wanted. Otherwise the answer is a mark
     * that goes wherever a number goes, and a chain that comes to it says which level was off.
     */
    static long record(Category category, Level level, Entity who, Supplier<Event> event) {
        return Blackbox.wants(category, level, who) ? record(event.get()) : Link.off(category, level);
    }

    static Open open(Event e) {
        SCOPES.link(e);
        e.id = Blackbox.recorder().reserve();
        return new Open(e, SCOPES.event(e.id));
    }

    /** The same without a cause: the event says it itself. */
    static Open openAlone(Event e) {
        e.id = Blackbox.recorder().reserve();
        return new Open(e, SCOPES.event(e.id));
    }

    static long close(Open o) {
        SCOPES.leave(o.mark);
        return write(o.event);
    }

    /** Nothing came of it after all. */
    static void drop(Open o) {
        SCOPES.leave(o.mark);
    }

    /** For an event that already knows its causes. */
    static long write(Event e) {
        Cost.about(e.category);
        return Blackbox.recorder().event(e);
    }

    // ---- last writers

    static void wrote(Field field, long event) {
        LAST[field.ordinal()] = event;
    }

    static long last(Field field) {
        return LAST[field.ordinal()];
    }

    static Event read(Event e, Field field) {
        return e.because(Link.Kind.STATE, last(field), field.name().toLowerCase(java.util.Locale.ROOT));
    }

    static void forgetWriters() {
        Arrays.fill(LAST, 0);
    }
}
