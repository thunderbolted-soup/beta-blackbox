package blackbox.agent;

import java.io.IOException;
import java.io.PrintWriter;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.Random;

/** A Random that writes down who asks it, into draws.txt of the run: one line a number. Slow, for looking for a difference. */
final class Draws extends Random {
    private static final int DEEP = 14;
    private final PrintWriter out;
    private int left;

    Draws(int most) {
        left = most;
        try {
            out = new PrintWriter(Files.newBufferedWriter(Paths.get("draws.txt")));
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }

    void close() {
        left = 0;
        out.close();
    }

    @Override
    protected int next(int bits) {
        int value = super.next(bits);
        if (out == null || left <= 0) return value;
        StringBuilder s = new StringBuilder().append(Dice.ticks).append(' ').append(value);
        int kept = 0;
        for (StackTraceElement f : new Throwable().getStackTrace()) {
            if (f.getClassName().startsWith("java.") || f.getClassName().startsWith("blackbox.")) continue;
            s.append(kept == 0 ? " " : " < ").append(Drive.names.readable(f));
            if (++kept == DEEP) break;
        }
        out.println(s);
        if (--left == 0) out.close();
        return value;
    }
}
