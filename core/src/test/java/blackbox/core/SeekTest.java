package blackbox.core;

import static org.junit.jupiter.api.Assertions.*;

import java.nio.file.*;
import java.util.*;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** The copies kept on the way change nothing but the time it takes: with many, with few, with every second thrown away. */
class SeekTest {
    @TempDir Path dir;

    private static String all(WorldLog.At at) {
        StringBuilder s = new StringBuilder();
        List<int[]> chunks = at.chunks();
        chunks.sort(Comparator.comparingInt((int[] c) -> c[0]).thenComparingInt(c -> c[1]));
        for (int[] c : chunks) {
            int hash = 0;
            for (int i = 0; i < 16 * 16 * 80; i += 3) {
                String is = at.state(c[0] << 4 | i & 15, i >> 8, c[1] << 4 | i >> 4 & 15);
                hash = hash * 31 + is.hashCode() + at.meta(c[0] << 4 | i & 15, i >> 8, c[1] << 4 | i >> 4 & 15);
            }
            s.append(c[0]).append(',').append(c[1]).append('=').append(hash).append(' ');
        }
        List<String> in = new ArrayList<>();
        for (BlockContent c : at.contents()) in.add(c.x + "," + c.y + "," + c.z + " " + c.holds + c.clocks);
        Collections.sort(in);
        return s.append(in).append(at.dimension()).append(at.seed()).toString();
    }

    @Test
    void copiesOnTheWayChangeNothing() throws Exception {
        WorldTest world = new WorldTest();
        world.dir = dir;
        world.r = world.start(10);
        world.run(700, true);
        world.r.close();
        Path live = Files.list(dir.resolve("live")).findFirst().orElseThrow();
        int every = Frames.EVERY, most = Frames.MOST;
        try {
            Frames.EVERY = Integer.MAX_VALUE; // from the beginning every time
            Recording plain = Recording.open(live);
            for (int[] kind : new int[][]{{1, 1000}, {3, 16}, {200, 128}}) {
                Frames.EVERY = kind[0];
                Frames.MOST = kind[1];
                Recording r = Recording.open(live);
                assertTrue(r.world.frames.size() <= kind[1] + 1);
                Seek seek = Seek.toAsk(r);
                Random random = new Random(5);
                for (int i = 0; i < 100; i++) {
                    long tick = random.nextInt(701);
                    assertEquals(all(plain.world.at(tick)), all(r.world.at(tick)), "tick " + tick);
                    seek.at(tick);
                    assertEquals(plain.world.at(tick).chunks().size(), seek.world().size());
                    Map<Integer, EntityTick> there = r.entitiesAt(tick);
                    assertEquals(there.size(), seek.entities().there().size());
                    for (EntityTick e : there.values()) assertSame(e, seek.entities().find(e.id).now);
                }
            }
        } finally {
            Frames.EVERY = every;
            Frames.MOST = most;
        }
    }
}
