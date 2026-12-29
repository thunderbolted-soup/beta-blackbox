package blackbox.agent;

import java.io.IOException;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * What happens in a run, as text, the same for every game: "at 60 place 8.5 113 8.5". Ticks count from the first one in
 * the world. # begins a remark. The same again and again, a little different every time:
 * <pre>
 * repeat n 24
 * at 20+35*n place 8.5 102 3.6+0.05*n
 * done
 * </pre>
 * n goes from 0 to 23; one repeat may stand in another. Sums are only looked for where there is a '*'.
 */
final class Steps {
    /** How many words follow, at least and at most. */
    private static final Map<String, int[]> COMMANDS = new java.util.TreeMap<>();

    private static void has(String command, int least, int most) {
        COMMANDS.put(command, new int[]{least, most});
    }

    static {
        has("fill", 7, 8); // x1 y1 z1 x2 y2 z2 block [meta], blocks by their old numbers
        has("block", 4, 5); // x y z block [meta]
        has("place", 3, 3); // x, height of the feet, z; what fell stands still
        has("velocity", 3, 3);
        has("push", 3, 3); // added to the velocity
        has("look", 2, 2); // yaw pitch
        has("key", 2, 2); // forward back left right jump sneak, or a name of LWJGL; down or up
        has("mouse", 2, 2); // left or right; down or up
        has("health", 1, 1);
        has("time", 1, 1);
        has("give", 3, 4); // slot item count [damage]
        has("spawn", 4, 4); // Zombie x y z
        has("clear", 0, 0); // everybody but the player is gone
        has("truth", 1, 1); // chunks around the player, for bbx same
        has("save", 1, 1);
        has("end", 0, 0);
        has("quit", 0, 0); // leaves as the cross of the window does, saving nothing of its own
        has("menu", 0, 0); // leaves by "Save and quit to title", then closes
    }

    static final class Step {
        final String command;
        final String[] args;

        Step(String command, String[] args) {
            this.command = command;
            this.args = args;
        }

        double number(int i) {
            return Double.parseDouble(args[i]);
        }

        int whole(int i) {
            return Integer.parseInt(args[i]);
        }

        boolean down(int i) {
            if (!args[i].equals("down") && !args[i].equals("up")) throw new IllegalArgumentException(this + ": down or up?");
            return args[i].equals("down");
        }

        @Override
        public String toString() {
            return args.length == 0 ? command : command + " " + String.join(" ", args);
        }
    }

    final String name;
    /** The world it wants: "world seed 12345", "world mobs no", "world difficulty 0", "world view 2". */
    long seed = 12345;
    boolean mobs = true;
    /** Its folder, when it was not made anew from the seed. */
    String world = "new";
    int difficulty = 2, view = 2;
    /** Of all its lines without remarks: two files of one name may differ. */
    int print;
    private final Map<Long, List<Step>> byTick = new HashMap<>();

    private Steps(String name) {
        this.name = name;
    }

    static Steps read(String file) throws IOException {
        if (file == null) return new Steps("none");
        Path path = Paths.get(file);
        return of(path.getFileName().toString().replaceAll("\\.txt$", ""), Files.readAllLines(path, StandardCharsets.UTF_8));
    }

    static Steps of(String name, List<String> lines) {
        Steps steps = new Steps(name);
        String[] texts = new String[lines.size()];
        for (int i = 0; i < texts.length; i++) {
            texts[i] = lines.get(i).replaceAll("#.*", "").trim();
            if (!texts[i].isEmpty()) steps.print = steps.print * 31 + texts[i].replaceAll("\\s+", " ").hashCode();
        }
        steps.read(texts, 0, texts.length, new HashMap<>());
        return steps;
    }

    /** The lines from one to another, with what each repeat around them stands at. */
    private void read(String[] texts, int from, int to, Map<String, Integer> at) {
        for (int i = from; i < to; i++) {
            String text = texts[i];
            if (text.isEmpty()) continue;
            String[] w = text.split("\\s+");
            if (w[0].equals("repeat")) {
                if (w.length != 3 || !w[1].matches("[a-z]+") || at.containsKey(w[1]) || !w[2].matches("\\d+")) throw new IllegalArgumentException(name + ", line " + (i + 1) + ": '" + text + "'. It has to be 'repeat NAME TIMES', and the name a new one");
                int end = i, open = 0;
                do {
                    if (end == to) throw new IllegalArgumentException(name + ", line " + (i + 1) + ": '" + text + "' has no 'done'");
                    if (texts[end].startsWith("repeat ")) open++;
                    if (texts[end].equals("done")) open--;
                    end++;
                } while (open > 0);
                for (int n = 0; n < Integer.parseInt(w[2]); n++) {
                    at.put(w[1], n);
                    read(texts, i + 1, end - 1, at);
                }
                at.remove(w[1]);
                i = end - 1;
                continue;
            }
            for (int k = 0; k < w.length; k++) if (w[k].contains("*")) w[k] = sum(w[k], at, i + 1);
            if (w[0].equals("world") && w.length == 3) {
                world(w[1], w[2]);
                continue;
            }
            int[] args = w.length < 3 ? null : COMMANDS.get(w[2]);
            if (!w[0].equals("at") || args == null || !w[1].matches("\\d+") || w.length < 3 + args[0] || w.length > 3 + args[1]) {
                throw new IllegalArgumentException(name + ", line " + (i + 1) + ": '" + text + "'. It has to be 'at TICK COMMAND' or 'world WHAT VALUE'. The commands are " + COMMANDS.keySet());
            }
            byTick.computeIfAbsent(Long.parseLong(w[1]), t -> new ArrayList<>()).add(new Step(w[2], Arrays.copyOfRange(w, 3, w.length)));
        }
    }

    /** 20+35*n-0.5*m, exactly: 3.6+0.05*3 is 3.75, as if it had been written so. */
    private String sum(String text, Map<String, Integer> at, int line) {
        BigDecimal all = BigDecimal.ZERO;
        for (String term : text.split("(?=[+-])")) {
            String[] f = term.replaceFirst("^[+-]", "").split("\\*", -1);
            BigDecimal one = BigDecimal.ONE;
            for (String x : f) {
                Integer n = at.get(x);
                if (n == null && !x.matches("\\d+(\\.\\d+)?")) throw new IllegalArgumentException(name + ", line " + line + ": '" + text + "' is not a sum like 20+35*n, or no repeat has that name");
                one = one.multiply(n == null ? new BigDecimal(x) : BigDecimal.valueOf(n));
            }
            all = term.startsWith("-") ? all.subtract(one) : all.add(one);
        }
        return all.signum() == 0 ? "0" : all.stripTrailingZeros().toPlainString();
    }

    private void world(String what, String value) {
        switch (what) {
            case "seed": seed = Long.parseLong(value); break;
            case "mobs": mobs = !value.equals("no"); break;
            case "difficulty": difficulty = Integer.parseInt(value); break;
            case "view": view = Integer.parseInt(value); break;
            default: throw new IllegalArgumentException(name + ": no such thing as 'world " + what + "'");
        }
    }

    List<Step> at(long tick) {
        return byTick.getOrDefault(tick, Collections.emptyList());
    }
}
