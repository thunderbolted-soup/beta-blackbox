package blackbox.core;

import static org.junit.jupiter.api.Assertions.*;

import java.nio.file.*;
import java.util.*;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** Whoever comes to a tick by a hundred jumps sees the same crowd, in the same pose, as somebody who has watched from the beginning. */
class CrowdTest {
    @TempDir Path dir;

    private Recording record(int ticks) throws Exception {
        Recorder r = new Recorder(dir, new HashMap<>(), new Settings(true, true, 10, 0, 1 << 30, Levels.NORMAL), e -> fail(e));
        Map<Integer, EntityTick.Track> tracks = new HashMap<>();
        Map<Integer, EntityTick> real = new TreeMap<>();
        Random random = new Random(7);
        String[] kinds = {"zombie", "chicken", "squid", "slime", "ghast", "arrow", "boat", "item"};
        for (int t = 1; t <= ticks; t++) {
            r.beginTick();
            if (real.size() < 60) {
                EntityTick e = new EntityTick();
                e.id = 1000 + t;
                e.who = kinds[random.nextInt(kinds.length)];
                e.hp = e.who.equals("item") || e.who.equals("arrow") || e.who.equals("boat") ? -1 : 20;
                real.put(e.id, e);
            }
            for (Iterator<EntityTick> i = real.values().iterator(); i.hasNext(); ) {
                EntityTick e = i.next();
                if (random.nextInt(300) == 0) {
                    i.remove();
                    continue;
                }
                if (e.id % 3 == 0) continue; // stands
                e.x += random.nextDouble() * 0.3;
                e.ground = random.nextInt(4) > 0;
                e.hurt = random.nextInt(30) == 0 ? 10 : Math.max(0, e.hurt - 1);
                e.look = e.who.equals("ghast") && random.nextInt(3) == 0 ? "charging" : e.who.equals("arrow") && t % 50 > 25 ? "stuck" : null;
            }
            if (r.beginEntities()) {
                for (EntityTick e : real.values()) r.entity(tracks.computeIfAbsent(e.id, i -> new EntityTick.Track()), r.name(e.who), e);
                r.endEntities();
            }
            r.player(new PlayerTick());
            r.endTick();
            if (t % 50 == 0) Thread.sleep(20);
        }
        r.close();
        return Recording.open(Files.list(dir.resolve("live")).findFirst().orElseThrow());
    }

    private static String pose(Actor a) {
        return a.who + " " + a.now.x + " " + a.was.x + " " + a.legs + " " + a.legsWas + " " + a.step + " " + a.wave + " " + a.waveWas + " " + a.spread + " " + a.spreadWas + " " + a.side + " " + a.age;
    }

    private static Map<Integer, String> poses(Crowd crowd) {
        Map<Integer, String> all = new TreeMap<>();
        for (Actor a : crowd.there()) all.put(a.id, pose(a));
        return all;
    }

    @Test
    void anyWayToATickGivesTheSameCrowd() throws Exception {
        Recording recording = record(900);
        Crowd crowd = new Crowd(recording);
        List<Map<Integer, String>> straight = new ArrayList<>();
        long first = recording.firstTick(), last = recording.lastTick();
        for (long t = first; t <= last; t++) {
            crowd.to(t);
            straight.add(poses(crowd));
            Map<Integer, EntityTick> there = recording.entitiesAt(t);
            assertEquals(there.keySet(), straight.get(straight.size() - 1).keySet(), "tick " + t);
            for (Actor a : crowd.there()) assertSame(there.get(a.id), a.now, "tick " + t);
        }
        Random random = new Random(3);
        long tick = 300;
        int seen = 0;
        for (int jump = 0; jump < 400; jump++) {
            tick = Math.max(first, Math.min(last, random.nextInt(3) == 0 ? first + random.nextInt((int) (last - first)) : tick + random.nextInt(7) - 3));
            crowd.to(tick);
            assertEquals(straight.get((int) (tick - first)), poses(crowd), "tick " + tick);
            seen += crowd.there().size();
        }
        assertTrue(seen > 400 * 30);
    }

    @Test
    void ticksOutsideTheRecordingAreItsEnds() throws Exception {
        Recording recording = record(120);
        Crowd crowd = new Crowd(recording);
        crowd.to(recording.lastTick());
        Map<Integer, String> end = poses(crowd);
        crowd.to(recording.lastTick() + 1000);
        assertEquals(end, poses(crowd));
        crowd.to(-5);
        assertEquals(recording.entitiesAt(recording.firstTick()).keySet(), poses(crowd).keySet());
    }
}
