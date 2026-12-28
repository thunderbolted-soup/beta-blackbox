package blackbox.core;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * How much detail of each category goes to the disk and how much is kept in memory for the last minute, see
 * docs/adr/0010. Never changes: a new setting is a new object.
 *
 * <p>WARN is the least there is. What is asked for below it counts as WARN, so that errors, alarms and what hurt the
 * player cannot be switched off by accident.
 */
public final class Levels {
    public enum Mode { NORMAL, DETAILED, CUSTOM }

    private static final int COUNT = Category.values().length;

    public static final Levels NORMAL = new Levels(Mode.NORMAL, all(Level.INFO), all(Level.DEBUG), -1, 0);

    public final Mode mode;
    /** TRACE only of the entity with this number, or of all when it is -1. */
    public final int entity;
    /** TRACE only this near to the player, in blocks, or anywhere when it is 0. With an entity named too, either is enough. */
    public final double radius;
    private final Level[] disk, memory;

    private Levels(Mode mode, Level[] disk, Level[] memory, int entity, double radius) {
        this.mode = mode;
        this.disk = disk;
        this.memory = memory;
        this.entity = Math.max(-1, entity);
        this.radius = Math.max(0, radius);
    }

    /** DEBUG on disk. TRACE only when something narrows it: all of it would be too much. */
    public static Levels detailed(int entity, double radius) {
        return new Levels(Mode.DETAILED, all(Level.DEBUG), all(entity >= 0 || radius > 0 ? Level.TRACE : Level.DEBUG), entity, radius);
    }

    /** The same with one category changed. The result is the user's own mode. */
    public Levels with(Category c, Level disk, Level memory) {
        Level[] d = this.disk.clone(), m = this.memory.clone();
        d[c.ordinal()] = floor(disk);
        m[c.ordinal()] = floor(memory);
        return new Levels(Mode.CUSTOM, d, m, entity, radius);
    }

    /** The same with TRACE narrowed in another way. */
    public Levels narrowed(int entity, double radius) {
        return mode == Mode.DETAILED ? detailed(entity, radius) : new Levels(mode, disk, memory, entity, radius);
    }

    /**
     * What the user chose: "INFO ai=TRACE sound=WARN", as {@link #text} writes it. The memory follows the disk: WARN means
     * that the category is of no interest at all, otherwise it holds DEBUG, and TRACE where the disk does or where DEBUG is
     * narrowed to something. What cannot be read is left at INFO and told.
     */
    public static Levels custom(String text, int entity, double radius, List<String> problems) {
        Level[] disk = all(Level.INFO);
        for (String word : text.trim().split("[\\s,]+")) {
            if (word.isEmpty()) continue;
            int equals = word.indexOf('=');
            Category c = equals < 0 ? null : Category.of(word.substring(0, equals).toLowerCase(Locale.ROOT));
            Level level = level(word.substring(equals + 1));
            if (level == null || equals >= 0 && c == null) problems.add("levels: '" + word + "' is not understood and left out");
            else if (c == null) Arrays.fill(disk, floor(level));
            else disk[c.ordinal()] = floor(level);
        }
        boolean narrow = entity >= 0 || radius > 0;
        Level[] memory = new Level[COUNT];
        for (int i = 0; i < COUNT; i++) {
            memory[i] = disk[i] == Level.WARN || disk[i] == Level.TRACE ? disk[i] : disk[i] == Level.DEBUG && narrow ? Level.TRACE : Level.DEBUG;
        }
        return new Levels(Mode.CUSTOM, disk, memory, entity, radius);
    }

    private static Level level(String name) {
        for (Level l : Level.values()) if (l.name().equalsIgnoreCase(name)) return l;
        return null;
    }

    /** The user's own mode: this with one category changed. */
    public Levels choose(Category c, Level level) {
        Level[] d = disk.clone();
        d[c.ordinal()] = floor(level);
        return custom(describe(d), entity, radius, new ArrayList<>());
    }

    /** What goes to the disk, in one line. */
    public String text() {
        return describe(disk);
    }

    private static Level[] all(Level level) {
        Level[] levels = new Level[COUNT];
        Arrays.fill(levels, level);
        return levels;
    }

    private static Level floor(Level level) {
        return level.ordinal() < Level.WARN.ordinal() ? Level.WARN : level;
    }

    /** A category this program does not know follows SYSTEM. */
    public Level disk(Category c) {
        return disk[(c == null ? Category.SYSTEM : c).ordinal()];
    }

    /** What is left out of the disk but kept for the last minute. Of no use when it is not more than {@link #disk}. */
    public Level memory(Category c) {
        return memory[(c == null ? Category.SYSTEM : c).ordinal()];
    }

    /** The most detailed level that is of any use to anybody. */
    public Level collected(Category c) {
        return disk(c).compareTo(memory(c)) > 0 ? disk(c) : memory(c);
    }

    public boolean narrow() {
        return entity >= 0 || radius > 0;
    }

    @Override
    public boolean equals(Object o) {
        return o instanceof Levels && describe().equals(((Levels) o).describe());
    }

    @Override
    public int hashCode() {
        return describe().hashCode();
    }

    /** For the file: the mode, the level of most categories and those that differ. */
    public Map<String, Object> describe() {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("mode", mode.name().toLowerCase(Locale.ROOT));
        m.put("disk", describe(disk));
        m.put("memory", describe(memory));
        m.put("trace", !narrow() ? "everywhere" : (entity < 0 ? "" : "entity " + entity) + (entity >= 0 && radius > 0 ? " or " : "")
                + (radius > 0 ? "within " + Event.show(radius) + " blocks" : ""));
        return m;
    }

    private static String describe(Level[] levels) {
        Level most = levels[0];
        int best = 0;
        for (Level l : Level.values()) {
            int n = 0;
            for (Level x : levels) if (x == l) n++;
            if (n > best) {
                best = n;
                most = l;
            }
        }
        StringBuilder s = new StringBuilder(most.name());
        for (Category c : Category.values()) if (levels[c.ordinal()] != most) s.append(' ').append(c.id).append('=').append(levels[c.ordinal()]);
        return s.toString();
    }
}
