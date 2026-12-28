package blackbox.core;

import static org.junit.jupiter.api.Assertions.*;

import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

class ScopesTest {
    final List<Event> recorded = new ArrayList<>();
    final Scopes scopes = new Scopes(e -> e.equals("me") ? null : e.toString(), this::record);

    long record(Event e) {
        recorded.add(e);
        return e.id = 100 + recorded.size();
    }

    static Event event(String who) {
        return new Event(Level.INFO, "a", "b", who);
    }

    String linked(String who) {
        Event e = event(who);
        scopes.link(e);
        return e.fields + " " + e.links;
    }

    @Test
    void nearestScopeIsTheCause() {
        assertEquals("{} []", linked("me"));
        scopes.entity("arrow#3", 7);
        int mark = scopes.event(9);
        assertEquals("{} [e9]", linked("me"));
        scopes.leave(mark);
        assertEquals("{during=arrow#3} [later:e7]", linked("me"));
        assertEquals("{} [later:e7]", linked("arrow#3"));
        scopes.deferred(5);
        assertEquals("{} [later:e5]", linked("me"));
        assertEquals(5, scopes.now());
        assertEquals("arrow#3", scopes.entity());
    }

    @Test
    void ownPlayerIsNotNamedAndHidesWhatIsAroundIt() {
        scopes.entity("boat#4", 7);
        scopes.entity("me", 0);
        assertEquals("{} []", linked("me"));
    }

    @Test
    void lazyEventIsRecordedOnceAndOnlyWhenNeeded() {
        scopes.entity("chicken#2", 7);
        int mark = scopes.lazy(() -> event("chicken#2"));
        assertEquals(7, scopes.now());
        assertEquals(0, recorded.size());
        assertEquals("{} [e101]", linked("chicken#2"));
        assertEquals("{} [e101]", linked("chicken#2"));
        assertEquals(1, recorded.size());
        assertEquals("[later:e7]", recorded.get(0).links.toString());
        scopes.leave(mark);
        assertEquals("{} [later:e7]", linked("chicken#2"));
    }

    @Test
    void leavingAnOuterScopeClosesForgottenOnes() {
        int outer = scopes.event(1);
        for (int i = 0; i < 40; i++) scopes.event(2 + i);
        scopes.leave(outer);
        assertEquals(0, scopes.now());
    }
}
