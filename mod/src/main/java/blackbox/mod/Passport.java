package blackbox.mod;

import net.fabricmc.loader.api.FabricLoader;
import org.lwjgl.opengl.Display;
import org.lwjgl.opengl.GL11;

import java.io.IOException;
import java.lang.management.ManagementFactory;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

/** On what the game runs and how it and its mods are set up. No names, no paths, no addresses. */
final class Passport {
    /** Keys whose value is not ours to write down. */
    private static final Pattern PRIVATE = Pattern.compile("(?i)server(?!s?_config)|user|account|session|token|pass|auth|uuid|address|\\bip\\b|host|url|mail|name$|key$|secret|path|dir$|folder|player");
    /** Numbers, yes and no, and single words. Anything longer may be written by a person. */
    private static final Pattern PLAIN = Pattern.compile("[\\p{Alnum}_.:+#/-]{1,48}");
    private static final Pattern PAIR = Pattern.compile("^(\\s*)\"?([\\w .:/-]+?)\"?\\s*[:=]\\s*(.*?)\\s*,?\\s*$");
    private static final int BIGGEST = 200_000;

    private Passport() {
    }

    static void fill(Map<String, Object> p) {
        p.put("machine", machine());
        Path game = FabricLoader.getInstance().getGameDir();
        p.put("options", pairs(game.resolve("options.txt")));
        p.put("configs", configs(FabricLoader.getInstance().getConfigDir()));
    }

    private static Map<String, Object> machine() {
        Map<String, Object> m = new LinkedHashMap<>();
        if (Display.isCreated()) {
            m.put("gpu", Personal.clean(GL11.glGetString(GL11.GL_RENDERER)));
            m.put("gpuVendor", Personal.clean(GL11.glGetString(GL11.GL_VENDOR)));
            m.put("driver", Personal.clean(GL11.glGetString(GL11.GL_VERSION)));
            m.put("screen", String.valueOf(Display.getDesktopDisplayMode()));
        }
        String cpu = System.getenv("PROCESSOR_IDENTIFIER");
        m.put("cpu", cpu == null ? System.getProperty("os.arch") : cpu);
        m.put("cpuThreads", Runtime.getRuntime().availableProcessors());
        if (ManagementFactory.getOperatingSystemMXBean() instanceof com.sun.management.OperatingSystemMXBean os) {
            m.put("memoryMb", os.getTotalMemorySize() >> 20);
            m.put("memoryFreeMb", os.getFreeMemorySize() >> 20);
        }
        m.put("heapMaxMb", Runtime.getRuntime().maxMemory() >> 20);
        m.put("os", System.getProperty("os.name") + " " + System.getProperty("os.version"));
        m.put("javaVendor", System.getProperty("java.vendor"));
        List<String> flags = new ArrayList<>();
        for (String a : ManagementFactory.getRuntimeMXBean().getInputArguments()) if (a.startsWith("-X") && PLAIN.matcher(a.replace("=", "")).matches()) flags.add(a);
        m.put("javaFlags", String.join(" ", flags));
        return m;
    }

    private static Map<String, Object> configs(Path dir) {
        Map<String, Object> all = new TreeMap<>();
        try (Stream<Path> files = Files.walk(dir, 6)) {
            for (Path f : (Iterable<Path>) files.filter(Files::isRegularFile).sorted()::iterator) {
                String name = dir.relativize(f).toString().replace('\\', '/'), low = name.toLowerCase(Locale.ROOT);
                if (!low.matches(".*\\.(ya?ml|properties|json5?|toml|cfg|conf|txt)") || low.contains("auth") || Files.size(f) > BIGGEST) continue;
                if (low.contains("server_configs")) continue; // settings a server has sent, the folder is named after it
                Map<String, Object> values = pairs(f);
                if (!values.isEmpty()) all.put(Personal.clean(name), values);
            }
        } catch (IOException e) {
            all.put("unreadable", e.getClass().getSimpleName());
        }
        return all;
    }

    /** "key: value" and "key=value" lines of yml, json, properties and options.txt; the group they are in goes before the key. */
    private static Map<String, Object> pairs(Path file) {
        Map<String, Object> values = new LinkedHashMap<>();
        List<String> groups = new ArrayList<>();
        List<Integer> depths = new ArrayList<>();
        try {
            for (String line : new String(Files.readAllBytes(file), StandardCharsets.UTF_8).split("\\R")) {
                Matcher m = PAIR.matcher(line);
                if (line.isBlank() || line.strip().startsWith("#") || line.strip().startsWith("//") || !m.matches()) continue;
                int depth = m.group(1).length();
                while (!depths.isEmpty() && depths.get(depths.size() - 1) >= depth) {
                    depths.remove(depths.size() - 1);
                    groups.remove(groups.size() - 1);
                }
                String key = m.group(2), value = m.group(3).replaceAll("^\"(.*)\"$", "$1").replaceAll("^'(.*)'$", "$1");
                if (value.isEmpty() || value.equals("{")) {
                    depths.add(depth);
                    groups.add(key);
                    continue;
                }
                String full = String.join(".", groups) + (groups.isEmpty() ? "" : ".") + key;
                boolean number = value.matches("-?\\d+(\\.\\d+)?|true|false");
                if (number && key.startsWith("key_")) values.put(full, value);
                else if (PRIVATE.matcher(key).find() && !number) values.put(full, "hidden");
                else values.put(full, number || PLAIN.matcher(value).matches() ? Personal.clean(value) : "text*" + value.length());
            }
        } catch (IOException e) {
            values.put("unreadable", e.getClass().getSimpleName());
        }
        return values;
    }
}
