package blackbox.cli;

import java.io.PrintStream;
import java.util.List;
import java.util.function.Supplier;

/** One page of an answer, so that it never floods the reader. Says on stderr how to get the next one. */
final class Page {
    static final int LIMIT = 200;
    /** A query can return billions of rows; past this many nobody needs the exact number. */
    private static final long COUNT = 1_000_000;

    private final PrintStream out;
    private final long offset, limit;
    private long rows;

    Page(PrintStream out, long offset, long limit) {
        if (offset < 0) throw new Main.Usage("--offset cannot be negative");
        if (limit < 1) throw new Main.Usage("--limit must be at least 1");
        this.out = out;
        this.offset = offset;
        this.limit = limit;
    }

    /** Is the next row on this page? */
    boolean wanted() {
        return rows >= offset && rows - offset < limit;
    }

    void row(Supplier<String> line) {
        if (wanted()) out.println(line.get());
        rows++;
    }

    void row(String line) {
        row(() -> line);
    }

    /** Counts a row that is shown some other way or not at all. False when counting on makes no sense. */
    boolean count() {
        return ++rows < Math.max(COUNT, offset + limit + 1);
    }

    <T> List<T> cut(List<T> all) {
        rows = all.size();
        int from = (int) Math.min(rows, offset);
        return all.subList(from, (int) (from + Math.min(rows - from, limit)));
    }

    void end() {
        if (rows == 0 || offset == 0 && rows <= limit) return;
        String all = rows >= COUNT && rows > offset + limit ? "more than " + (rows - 1) : Long.toString(rows);
        if (offset >= rows) System.err.println("nothing at --offset " + offset + ": the answer has " + all + " rows");
        else System.err.println("shown " + (offset + 1) + ".." + Math.min(rows, offset + limit) + " of " + all
                + (rows > offset + limit ? ", next: --offset " + (offset + limit) : ", this is the end"));
    }
}
