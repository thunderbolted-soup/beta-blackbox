package blackbox.agent;

import java.lang.instrument.Instrumentation;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.Arrays;
import java.util.HashMap;
import java.util.Map;

/**
 * Records the plain game as the mod records the modded one, docs/adr/0040. -javaagent:blackbox-agent.jar=names=FILE;dir=FOLDER;scenario=FILE;seed=N
 * To try the agent itself: record=no; loose=yes leaves chance and time alone; poke=at 90 push 0.000001 0 0 is a step that
 * the recording does not tell of; pulse=FILE writes the state of the game as one number a tick.
 * trace=World.<init>#1:200000 writes who draws from that Random into draws.txt, #1:1300-1315:200000 only in those ticks.
 * side=modded: the game of Babric with its mods. The agent only leads it, the mod records.
 * Nothing of the game is changed on the disk.
 */
public final class Agent {
    private Agent() {
    }

    public static void premain(String args, Instrumentation in) {
        try {
            Map<String, String> opt = new HashMap<>();
            for (String part : (args == null ? "" : args).split(";")) {
                int eq = part.indexOf('=');
                if (eq > 0) opt.put(part.substring(0, eq), part.substring(eq + 1));
            }
            if (!opt.containsKey("names")) throw new IllegalArgumentException("names=FILE is missing: the table mappings.tiny of biny");
            boolean modded = "modded".equals(opt.get("side")), record = !"no".equals(opt.get("record"));
            Names names = new Names(Paths.get(opt.get("names")), modded ? Names.INTERMEDIARY : Names.OFFICIAL);
            Path dir = Paths.get(opt.getOrDefault("dir", "blackbox"));
            Steps steps = Steps.read(opt.get("scenario"));
            if (opt.containsKey("seed")) steps.seed = Long.parseLong(opt.get("seed"));
            if (opt.containsKey("world")) steps.world = opt.get("world");
            Drive.names = Dice.names = names;
            Drive.steps = steps;
            if (opt.containsKey("poke")) Drive.poke = Steps.of("poke", Arrays.asList(opt.get("poke").split(",")));
            if (opt.containsKey("pulse")) Drive.pulse = new Pulse(Paths.get(opt.get("pulse")));
            Dice.traced = opt.get("trace");
            boolean loose = "yes".equals(opt.get("loose"));
            Drive.loose = loose;
            in.addTransformer(new Pace(names, modded && record, loose));
            if (!record) say("ready, nothing is recorded");
            else if (modded) {
                Drive.teller = new Modded(names);
                say("ready, the mod records");
            } else {
                Hooks hooks = new Hooks(names);
                Vanilla game = new Vanilla(names, dir, steps);
                Spy.game = game;
                Drive.teller = game;
                in.addTransformer(hooks);
                say("ready, " + hooks.count() + " hooks");
            }
        } catch (Throwable t) { // a game that is not recorded would look like one in which nothing happened
            say("FAILED to start: " + t);
            t.printStackTrace();
            Runtime.getRuntime().halt(3);
        }
    }

    static void say(String s) {
        System.out.println("AGENT " + s);
    }
}
