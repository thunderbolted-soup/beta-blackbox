package testkit;

import net.minecraft.world.chunk.Chunk;
import net.minecraft.world.chunk.EmptyChunk;

import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.LongAdder;

public final class Lookups {
    public static final boolean ON = Boolean.getBoolean("testkit.lookups");
    private static final ConcurrentHashMap<String, LongAdder> COUNTS = new ConcurrentHashMap<>();

    private Lookups() {
    }

    public static void got(Chunk chunk, int x, int z) {
        String thread = Thread.currentThread().getName().replaceAll(" \\(.*", "");
        COUNTS.computeIfAbsent(thread + " asked", k -> new LongAdder()).increment();
        if (chunk == null || chunk instanceof EmptyChunk || chunk.x == x && chunk.z == z) return;
        COUNTS.computeIfAbsent(thread + " got another chunk", k -> new LongAdder()).increment();
        if (COUNTS.get(thread + " got another chunk").sum() <= 5) {
            Scenario.say("wrong chunk on " + thread + ": asked " + x + "," + z + " got " + chunk.x + "," + chunk.z);
        }
    }

    static void report() {
        COUNTS.forEach((what, n) -> Scenario.say("lookups " + what + " " + n));
    }
}
