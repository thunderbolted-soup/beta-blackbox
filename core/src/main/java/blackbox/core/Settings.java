package blackbox.core;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * What the user can change while playing. Read by both threads, replaced as a whole. The names and the usual values are
 * here, so that the mod and the agent of the plain game understand the same file in the same way.
 */
public final class Settings {
    /** Everything there is in the file, with its usual value. The type of the value is the type of the option. */
    public static final Map<String, Object> DEFAULTS;
    private static final Map<String, double[]> LIMITS = new LinkedHashMap<>();

    static {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("recording", true);
        m.put("mode", "normal");
        m.put("keepMinutes", 10);
        m.put("afterSeconds", 10);
        m.put("diskGb", 2.0);
        m.put("saveOnDamage", true);
        m.put("saveOnDeath", true);
        m.put("saveOnCrash", true);
        m.put("saveOnJump", true);
        m.put("saveOnThreads", true);
        m.put("screenshots", true);
        m.put("messages", true);
        m.put("levels", "INFO");
        m.put("traceEntity", -1);
        m.put("traceRadius", 0);
        m.put("cameraSpeed", 12);
        m.put("viewerHints", true);
        DEFAULTS = Collections.unmodifiableMap(m);
        LIMITS.put("keepMinutes", new double[]{1, 60});
        LIMITS.put("afterSeconds", new double[]{0, 60});
        LIMITS.put("diskGb", new double[]{0.5, 50});
        LIMITS.put("traceEntity", new double[]{-1, Integer.MAX_VALUE});
        LIMITS.put("traceRadius", new double[]{0, 256});
        LIMITS.put("cameraSpeed", new double[]{1, 64});
    }

    public final boolean recording, saveOnDamage, saveOnDeath, saveOnCrash, saveOnJump, saveOnThreads, screenshots, messages;
    public final int keepMinutes, afterSeconds;
    public final long diskBytes;
    public final Levels levels;
    /** As in the file. */
    public final Map<String, Object> values;
    long keepMillis; // tests shorten it

    private Settings(Map<String, Object> values, long diskBytes, Levels levels) {
        this.values = Collections.unmodifiableMap(values);
        this.recording = (Boolean) values.get("recording");
        this.saveOnDamage = (Boolean) values.get("saveOnDamage");
        this.saveOnDeath = (Boolean) values.get("saveOnDeath");
        this.saveOnCrash = (Boolean) values.get("saveOnCrash");
        this.saveOnJump = (Boolean) values.get("saveOnJump");
        this.saveOnThreads = (Boolean) values.get("saveOnThreads");
        this.screenshots = (Boolean) values.get("screenshots");
        this.messages = (Boolean) values.get("messages");
        this.keepMinutes = (Integer) values.get("keepMinutes");
        this.keepMillis = this.keepMinutes * 60_000L;
        this.afterSeconds = (Integer) values.get("afterSeconds");
        this.diskBytes = diskBytes;
        this.levels = levels;
    }

    public Settings(boolean recording, boolean saveOnDamage, int keepMinutes, int afterSeconds, long diskBytes, Levels levels) {
        this(some(recording, saveOnDamage, keepMinutes, afterSeconds), diskBytes, levels);
    }

    public Settings(boolean recording, boolean saveOnDamage, int keepMinutes, int afterSeconds, long diskBytes) {
        this(recording, saveOnDamage, keepMinutes, afterSeconds, diskBytes, Levels.NORMAL);
    }

    private static Map<String, Object> some(boolean recording, boolean saveOnDamage, int keepMinutes, int afterSeconds) {
        Map<String, Object> m = new LinkedHashMap<>(DEFAULTS);
        m.put("recording", recording);
        m.put("saveOnDamage", saveOnDamage);
        m.put("keepMinutes", Math.max(1, keepMinutes));
        m.put("afterSeconds", Math.max(0, afterSeconds));
        return m;
    }

    public static Settings defaults() {
        return of(DEFAULTS, new ArrayList<>());
    }

    /**
     * Never fails: what is missing has its usual value, and so has what makes no sense, with a line about it in
     * problems. Names that are not known are left alone, a newer version may have written them.
     */
    public static Settings of(Map<String, ?> from, List<String> problems) {
        Map<String, Object> values = new LinkedHashMap<>();
        for (Map.Entry<String, Object> option : DEFAULTS.entrySet()) {
            String name = option.getKey();
            Object usual = option.getValue(), given = from.get(name);
            Object value = given == null ? usual : read(name, String.valueOf(given).trim(), usual);
            if (value == null) {
                problems.add(name + ": '" + given + "' is not " + wanted(name, usual) + ", " + usual + " is used");
                value = usual;
            }
            values.put(name, value);
        }
        List<String> odd = new ArrayList<>();
        Levels levels = levels(values, odd);
        if (!odd.isEmpty()) {
            problems.addAll(odd);
            values.put("levels", Levels.custom((String) values.get("levels"), -1, 0, new ArrayList<>()).text());
        }
        return new Settings(values, (long) ((Double) values.get("diskGb") * (1L << 30)), levels);
    }

    private static Levels levels(Map<String, Object> values, List<String> problems) {
        int entity = (Integer) values.get("traceEntity"), radius = (Integer) values.get("traceRadius");
        Levels custom = Levels.custom((String) values.get("levels"), entity, radius, problems);
        String mode = (String) values.get("mode");
        return mode.equals("custom") ? custom : mode.equals("detailed") ? Levels.detailed(entity, radius) : Levels.NORMAL;
    }

    private static Object read(String name, String text, Object usual) {
        if (usual instanceof Boolean) return text.equals("true") ? Boolean.TRUE : text.equals("false") ? Boolean.FALSE : null;
        if (name.equals("mode")) {
            String mode = text.toLowerCase(Locale.ROOT);
            return mode.equals("normal") || mode.equals("detailed") || mode.equals("custom") ? mode : null;
        }
        if (usual instanceof String) return text;
        try {
            double number = usual instanceof Integer ? Integer.parseInt(text) : Double.parseDouble(text);
            double[] limits = LIMITS.get(name);
            if (!(number >= limits[0] && number <= limits[1])) return null;
            return usual instanceof Integer ? (Object) (int) number : (Object) number;
        } catch (NumberFormatException e) {
            return null;
        }
    }

    private static String wanted(String name, Object usual) {
        if (usual instanceof Boolean) return "true or false";
        if (name.equals("mode")) return "normal, detailed or custom";
        double[] limits = LIMITS.get(name);
        return (usual instanceof Integer ? "a whole number" : "a number") + " from " + Event.show(limits[0]) + " to " + Event.show(limits[1]);
    }

    /** The same with other levels: a test or a start-up option put them there. */
    public Settings with(Levels levels) {
        return levels == this.levels ? this : new Settings(new LinkedHashMap<>(values), diskBytes, levels);
    }

    /** The same with nothing recorded. */
    public Settings off() {
        Map<String, Object> m = new LinkedHashMap<>(values);
        m.put("recording", false);
        return new Settings(m, diskBytes, levels);
    }

    /** The file that the settings screen writes, for a program without a library for it. Never fails. */
    public static Settings read(Path file, List<String> problems) {
        Map<String, String> found = new LinkedHashMap<>();
        try {
            for (String line : Files.readAllLines(file, StandardCharsets.UTF_8)) {
                int colon = line.indexOf(':');
                if (colon < 1 || line.startsWith("#") || line.startsWith(" ")) continue;
                String value = line.substring(colon + 1).trim();
                if (value.length() > 1 && value.startsWith("\"") && value.endsWith("\"")) value = value.substring(1, value.length() - 1);
                found.put(line.substring(0, colon).trim(), value);
            }
        } catch (IOException e) {
            problems.add("cannot read " + file.getFileName() + ": " + e.getClass().getSimpleName() + ", the usual settings are used");
        }
        return of(found, problems);
    }
}
