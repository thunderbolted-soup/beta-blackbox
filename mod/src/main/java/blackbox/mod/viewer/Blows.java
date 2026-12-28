package blackbox.mod.viewer;

import blackbox.core.Actor;
import blackbox.core.Event;
import blackbox.core.PlayerTick;
import blackbox.core.Recording;
import blackbox.core.Seek;

import java.util.HashMap;
import java.util.Map;
import java.util.TreeMap;

/** From which side the player was hit: the view tilts away from it. The recording says who hit, and where everybody stood. */
final class Blows {
    /** So long after a blow the view still tilts, and a little more. */
    private static final int LASTS = 12;
    private final TreeMap<Long, Integer> by = new TreeMap<>();
    private final Map<Long, Float> sides = new HashMap<>();
    private final Track track;
    private final Seek seek;

    Blows(Recording recording, Track track, Seek seek) {
        this.track = track;
        this.seek = seek;
        if (track.empty()) return;
        for (Event e : recording.events) {
            if (!e.category.equals("damage") || !e.name.equals("hit") || e.who == null || !e.who.startsWith("player#")) continue;
            String who = String.valueOf(e.fields.get("by"));
            by.put(e.tick, Stacks.number(who.substring(who.indexOf('#') + 1), -1));
        }
    }

    float side(long tick) {
        Map.Entry<Long, Integer> last = by.floorEntry(tick);
        return last == null || tick - last.getKey() > LASTS ? 0 : sides.computeIfAbsent(last.getKey(), t -> side(t, last.getValue()));
    }

    /** Worked out when somebody gets there: in a long recording it would mean reading all of it again. */
    private float side(long hit, int number) {
        long now = seek.tick();
        Actor who = seek.at(hit - 1).entities().find(number); // a creeper is not there any more at the end of the tick
        PlayerTick me = track.at(hit);
        // without anybody the game takes the front or the back by chance
        float side = who == null ? 0 : (float) Math.toDegrees(Math.atan2(who.now.z - me.z, who.now.x - me.x)) - me.yaw;
        seek.at(now);
        return side;
    }
}
