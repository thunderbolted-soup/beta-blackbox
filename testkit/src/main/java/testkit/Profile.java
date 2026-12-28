package testkit;

import java.util.HashMap;
import java.util.Map;

/** -Dtestkit.profile=true: looks at the game thread a thousand times a second and says at the end where the recorder was. */
final class Profile extends Thread {
    private final Thread game = Thread.currentThread();
    private final Map<String, Integer> where = new HashMap<>();
    private final Map<String, Integer> within = new HashMap<>();
    private int all, ours;

    private Profile() {
        super("Testkit profile");
        setDaemon(true);
    }

    static void begin() {
        Profile p = new Profile();
        p.start();
        Runtime.getRuntime().addShutdownHook(new Thread(p::tell));
    }

    @Override
    public void run() {
        while (true) {
            try {
                Thread.sleep(1);
            } catch (InterruptedException e) {
                return;
            }
            StackTraceElement[] stack = game.getStackTrace();
            synchronized (where) {
                all++;
                String hook = null, inside = stack.length == 0 ? "" : stack[0].getClassName() + "." + stack[0].getMethodName();
                for (StackTraceElement f : stack) {
                    if (f.getClassName().startsWith("blackbox.") && !f.getMethodName().equals("observe") && !f.getMethodName().contains("lambda$")) hook = f.getClassName() + "." + f.getMethodName();
                }
                if (hook == null || !inside.startsWith("blackbox") && stack[0].getClassName().startsWith("net.minecraft")) continue;
                ours++;
                where.merge(hook, 1, Integer::sum);
                where.merge("    at the top: " + inside, 1, Integer::sum);
                if (hook.endsWith(".shutdown")) continue;
                java.util.Set<String> lines = new java.util.HashSet<>(); // with everything that is called from there
                for (StackTraceElement f : stack) if (f.getClassName().startsWith("blackbox.")) lines.add(f.getClassName().substring(9) + "." + f.getMethodName() + ":" + f.getLineNumber());
                for (String line : lines) within.merge(line, 1, Integer::sum);
            }
        }
    }

    private void tell() {
        synchronized (where) {
            Scenario.say("profile: " + ours + " of " + all + " samples in the recorder");
            where.entrySet().stream().sorted((a, b) -> b.getValue() - a.getValue()).limit(40).forEach(e -> Scenario.say("profile " + e.getValue() + " " + e.getKey()));
            within.entrySet().stream().sorted((a, b) -> b.getValue() - a.getValue()).limit(60).forEach(e -> Scenario.say("within " + e.getValue() + " " + e.getKey()));
        }
    }
}
