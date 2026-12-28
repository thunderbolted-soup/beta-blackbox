package blackbox.core;

import static org.junit.jupiter.api.Assertions.*;

import java.nio.file.*;
import java.util.*;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** Whoever listens to a replay has the same world after a hundred jumps as somebody who has just opened the file. */
class ReplayTest {
    @TempDir Path dir;

    @Test
    void anyWayToATickGivesTheSameWorld() throws Exception {
        WorldTest world = new WorldTest();
        world.dir = dir;
        world.r = world.start(10);
        world.run(700, true);
        world.r.close();
        Path live = Files.list(dir.resolve("live")).findFirst().orElseThrow();
        Recording recording = Recording.open(live);
        Replay replay = new Replay(recording);
        Map<Long, int[]> seen = new HashMap<>();
        Replay.Sink sink = new Replay.Sink() {
            @Override
            public void chunk(int x, int z) {
                int[] cells = new int[16 * 4096];
                int[][] sections = replay.open(x, z);
                for (int y = 0; y < 16; y++) if (sections[y] != null) System.arraycopy(sections[y], 0, cells, y * 4096, 4096);
                seen.put(Blocks.key(x, z), cells);
            }

            @Override
            public void gone(int x, int z) {
                assertNotNull(seen.remove(Blocks.key(x, z)));
            }

            @Override
            public void block(int x, int y, int z, int cell) {
                seen.get(Blocks.key(x >> 4, z >> 4))[Blocks.place(x, y, z)] = cell;
            }
        };
        Random random = new Random(3);
        long tick = 300;
        int chunks = 0;
        for (int jump = 0; jump < 150; jump++) {
            tick = Math.max(0, Math.min(700, random.nextInt(3) == 0 ? random.nextInt(700) : tick + random.nextInt(7) - 3)); // far, or some steps
            replay.to(tick);
            replay.tell(sink);
            WorldLog.At at = recording.world.at(tick);
            assertEquals(at.chunks().size(), seen.size());
            for (int[] c : at.chunks()) {
                int[] cells = seen.get(Blocks.key(c[0], c[1]));
                for (int i = 0; i < cells.length; i++) {
                    int x = c[0] << 4 | i & 15, y = i >> 8, z = c[1] << 4 | i >> 4 & 15;
                    String is = cells[i] >> 4 == 0 ? "" : replay.names().get((cells[i] >> 4) - 1);
                    if (!is.equals(at.state(x, y, z)) || (cells[i] & 15) != at.meta(x, y, z)) fail("tick " + tick + " at " + x + "," + y + "," + z);
                }
                chunks++;
            }
        }
        assertTrue(chunks > 500);
    }

    /** What is lost with a damaged block is not known; everything after it keeps its own name. */
    @Test
    void aDamagedBlockDoesNotRenameTheOthers() throws Exception {
        WorldTest world = new WorldTest();
        world.dir = dir;
        world.r = world.start(10);
        for (int i = 0; i < 70; i++) { // something new to be named again and again
            world.r.name("mod:thing" + i);
            world.run(10, true);
            Thread.sleep(40); // a block takes a second, and there have to be some
        }
        world.r.close();
        Path live = Files.list(dir.resolve("live")).findFirst().orElseThrow();
        List<String> whole = Recording.open(live).world.names;
        int lost = 0;
        for (Path file : (Iterable<Path>) Files.list(live).filter(f -> f.toString().endsWith(".bbs"))::iterator) {
            byte[] good = Files.readAllBytes(file);
            Buf.In in = new Buf.In(good, 8, good.length);
            in.str();
            while (in.at < in.end) { // every block of it, one at a time
                in.i32();
                int packed = in.i32(), middle = in.at + 4 + packed / 2;
                in.at += 4 + packed;
                byte[] bad = good.clone();
                bad[middle] ^= 0x55;
                Files.write(file, bad);
                Recording r = Recording.open(live);
                assertFalse(r.problems.isEmpty());
                new Replay(r).to(700);
                List<String> names = r.world.names;
                for (int i = 0; i < names.size(); i++) {
                    if (names.get(i).startsWith("?")) lost++;
                    else assertEquals(whole.get(i), names.get(i));
                }
            }
            Files.write(file, good);
        }
        assertTrue(lost > 0);
    }
}
