package blackbox.core;

import java.util.Arrays;
import java.util.function.Function;
import java.util.function.Supplier;
import java.util.function.ToLongFunction;

/**
 * What the game thread is doing right now, innermost last. A new event gets its cause from the innermost scope.
 * Every enter returns a mark for {@link #leave}, so a scope that was never closed cannot outlive the one around it.
 */
public final class Scopes {
    private enum Kind { EVENT, DEFERRED, LAZY, ENTITY }

    private final Function<Object, String> nameOf;
    private final ToLongFunction<Event> record;
    private Kind[] kinds = new Kind[16];
    private long[] ids = new long[16];
    private Object[] things = new Object[16];
    private int depth;

    /** nameOf may return null: then the entity is not worth naming in the event, as the player is. */
    public Scopes(Function<Object, String> nameOf, ToLongFunction<Event> record) {
        this.nameOf = nameOf;
        this.record = record;
    }

    /** Inside something already numbered. */
    public int event(long id) {
        return enter(Kind.EVENT, id, null);
    }

    /** Inside something that an event put off until now. */
    public int deferred(long id) {
        return enter(Kind.DEFERRED, id, null);
    }

    /** Inside something not worth recording unless it causes something. */
    public int lazy(Supplier<Event> event) {
        return enter(Kind.LAZY, 0, event);
    }

    /** This entity is being calculated; born is the event that made it, or 0. */
    public int entity(Object entity, long born) {
        return enter(Kind.ENTITY, born, entity);
    }

    private int enter(Kind kind, long id, Object thing) {
        if (depth == kinds.length) {
            kinds = Arrays.copyOf(kinds, depth * 2);
            ids = Arrays.copyOf(ids, depth * 2);
            things = Arrays.copyOf(things, depth * 2);
        }
        kinds[depth] = kind;
        ids[depth] = id;
        things[depth] = thing;
        return depth++;
    }

    public void leave(int mark) {
        while (depth > mark) things[--depth] = null;
    }

    /** Gives the event its cause. */
    public void link(Event e) {
        link(e, depth - 1);
    }

    private void link(Event e, int at) {
        if (at < 0) return;
        if (kinds[at] == Kind.LAZY) {
            Event late = (Event) ((Supplier<?>) things[at]).get();
            link(late, at - 1);
            ids[at] = record.applyAsLong(late);
            kinds[at] = Kind.EVENT;
            things[at] = null;
        }
        if (kinds[at] == Kind.ENTITY) {
            String name = nameOf.apply(things[at]);
            if (name != null && !name.equals(e.who)) e.with("during", name);
        }
        e.because(kinds[at] == Kind.EVENT ? Link.Kind.CALL : Link.Kind.LATER, ids[at]);
    }

    /** The entity being calculated, or null. */
    public Object entity() {
        for (int at = depth - 1; at >= 0; at--) {
            if (kinds[at] == Kind.ENTITY) return things[at];
        }
        return null;
    }

    /** The event to remember on something that will happen later, or 0. */
    public long now() {
        for (int at = depth - 1; at >= 0; at--) {
            if (kinds[at] != Kind.LAZY) return ids[at];
        }
        return 0;
    }
}
