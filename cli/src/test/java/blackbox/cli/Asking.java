package blackbox.cli;

import static org.junit.jupiter.api.Assertions.*;

import blackbox.core.*;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import org.junit.jupiter.api.io.TempDir;

/** Makes recordings with the real recorder and asks them the way a user does. */
abstract class Asking {
    @TempDir Path dir;
    String errors;
    Map<String, String> mods = Map.of("halite", "1.0");

    /** What the command prints. What it says on the side is left in {@link #errors}. */
    String ask(Object... args) throws Exception {
        ByteArrayOutputStream text = new ByteArrayOutputStream(), side = new ByteArrayOutputStream();
        PrintStream err = System.err;
        Main.out = new PrintStream(text, true, StandardCharsets.UTF_8);
        System.setErr(new PrintStream(side, true, StandardCharsets.UTF_8));
        try {
            Main.run(Arrays.stream(args).map(Object::toString).toArray(String[]::new));
        } finally {
            System.setErr(err);
            errors = side.toString(StandardCharsets.UTF_8);
        }
        return text.toString(StandardCharsets.UTF_8).replace("\r\n", "\n");
    }

    String refused(Object... args) {
        return assertThrows(Main.Usage.class, () -> ask(args)).getMessage();
    }

    interface Script {
        void tick(Recorder r, PlayerTick p, int tick);
    }

    /** A saved moment made by the real recorder. */
    Path moment(int ticks, Script script) throws Exception {
        Recorder r = new Recorder(dir, Map.of("game", "test", "mods", mods),
                new Settings(true, false, 10, 0, 1L << 30), t -> fail(t));
        FrameTick f = new FrameTick();
        f.screen = "none";
        for (int t = 1; t <= ticks; t++) {
            for (int i = 0; i < 3; i++) { // the tick runs inside the third frame
                f.nanos += 16_666_667;
                f.ticks = i == 2 ? 1 : 0;
                r.frame(f);
            }
            r.beginTick();
            PlayerTick p = new PlayerTick();
            p.ground = true;
            p.hp = 20;
            script.tick(r, p, t);
            r.player(p);
            if (t == ticks) r.requestSave("test");
            r.endTick();
            if (t % 100 == 0) Thread.sleep(2); // slower than the disk, or ticks are dropped
        }
        r.close();
        try (var files = Files.list(dir.resolve("moments"))) {
            return files.filter(p -> p.toString().endsWith(".bbx")).findFirst().orElseThrow();
        }
    }
}
