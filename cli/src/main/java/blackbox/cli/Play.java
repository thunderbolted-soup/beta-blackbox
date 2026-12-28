package blackbox.cli;

import java.nio.file.*;
import java.util.*;

/** bbx run: plays a scenario. How a game is started, and when it must not be, is known to tools/testgame.py alone. */
final class Play {
    private Play() {
    }

    static int run(List<String> plain, Map<String, String> opt) throws Exception {
        if (plain.size() < 2) throw new Main.Usage("run needs a SCENARIO, the name of a file in scenarios/ without .txt");
        String root = System.getenv("BBX_ROOT"), scenario = plain.get(1), target = opt.getOrDefault("target", "vanilla");
        if (root == null) throw new Main.Usage("run only works from the project: bash tools/bbx run ...");
        if (!Files.exists(Path.of(root, "scenarios", scenario + ".txt"))) throw new Main.Usage("no file scenarios/" + scenario + ".txt");
        if (!Set.of("vanilla", "base", "pack").contains(target)) throw new Main.Usage("--target is vanilla, base or pack");
        String name = opt.getOrDefault("as", scenario + "-" + target);
        List<String> call = new ArrayList<>(List.of("python", root + "/tools/testgame.py", "run", name, "--target", target, "--scenario", scenario, "--seconds", opt.getOrDefault("seconds", "300")));
        for (String key : List.of("seed", "world")) if (opt.containsKey(key)) call.addAll(List.of("--" + key, opt.get(key)));
        Main.out.flush();
        int code = new ProcessBuilder(call).inheritIO().start().waitFor();
        Path folder = Path.of(root, "local", "runs", name);
        if (code != 0) return code;
        Path end = Main.ending(folder);
        if (end == null) throw new Main.Usage("the game did not come to the end of the scenario, see " + folder.resolve("game.log"));
        Main.out.println(end);
        return 0;
    }
}
