package blackbox.cli;

import java.nio.file.*;
import java.util.*;
import java.util.regex.*;
import java.util.stream.Stream;

/** Turns class_127.method_1355 into LivingEntity.damage when the biny table is on this machine. */
final class Mappings {
    private static final Pattern NAME = Pattern.compile("(?:class|method|field)_\\d+");
    private static Map<String, String> names;

    private Mappings() {
    }

    static String readable(String text) {
        if (!NAME.matcher(text).find()) return text;
        if (names == null) names = load();
        return NAME.matcher(text).replaceAll(m -> Matcher.quoteReplacement(names.getOrDefault(m.group(), m.group())));
    }

    private static Map<String, String> load() {
        Map<String, String> found = new HashMap<>();
        try {
            String set = System.getenv("BBX_MAPPINGS");
            Path file = set != null ? Path.of(set) : null;
            Path cache = Path.of(System.getProperty("user.home"), ".gradle", "caches", "fabric-loom", "b1.7.3");
            if (file == null && Files.isDirectory(cache)) {
                try (Stream<Path> all = Files.find(cache, 2, (p, a) -> p.endsWith("mappings.tiny") && p.toString().contains("biny"))) {
                    file = all.findFirst().orElse(null);
                }
            }
            if (file == null) return found;
            for (String line : Files.readAllLines(file)) {
                String[] c = line.split("\t");
                // c inter client server named | <tab> m|f desc inter client server named
                boolean type = c[0].equals("c"), member = c.length > 6 && c[0].isEmpty() && (c[1].equals("m") || c[1].equals("f"));
                if (!type && !member) continue;
                String from = c[type ? 1 : 3], to = c[c.length - 1];
                found.putIfAbsent(from.substring(from.lastIndexOf('/') + 1), to.substring(to.lastIndexOf('/') + 1));
            }
        } catch (Exception e) {
            System.err.println("bbx: names stay raw, the mapping table is unreadable: " + e);
        }
        return found;
    }
}
