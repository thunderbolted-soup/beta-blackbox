package blackbox.agent;

/** What the changed classes of the game call. Nothing thrown in here gets into the game. */
public final class Spy {
    static Vanilla game;
    private static final Hooks.At[] AT = Hooks.At.values();
    private static int failures;

    private Spy() {
    }

    public static void enter(int at, Object self, Object[] args) {
        try {
            game.enter(AT[at], self, args);
        } catch (Throwable t) {
            failed(AT[at], t);
        }
    }

    /** @param result null for a method that returns nothing, and when it has thrown */
    public static void leave(int at, Object self, Object[] args, Object result) {
        try {
            game.leave(AT[at], self, args, result);
        } catch (Throwable t) {
            failed(AT[at], t);
        }
    }

    private static void failed(Hooks.At at, Throwable t) {
        if (failures++ >= 5) return;
        Agent.say("FAILED at " + at + ": " + t);
        t.printStackTrace();
        game.failed(at, t);
    }
}
