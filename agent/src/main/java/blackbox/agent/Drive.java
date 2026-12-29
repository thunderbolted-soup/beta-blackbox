package blackbox.agent;

import java.lang.reflect.Field;
import java.util.Arrays;

/**
 * Leads a game through a scenario: opens the world, says when each step is due, presses keys. {@link Pace} calls it. Who
 * records is somebody else, {@link Teller}: the agent in the plain game, the mod in the modded one.
 */
public final class Drive {
    /** Whoever writes the recording. */
    interface Teller {
        /** The first step is about to come: which scenario this is, so that two runs can be compared. */
        void scenario(Steps steps, boolean inStep) throws Exception;

        /** A step begins: its event is the cause of what it does. */
        long step(String what, long at) throws Exception;

        void stepEnds() throws Exception;

        /** It has put the player somewhere. */
        void placed(long step) throws Exception;

        void truth(int chunks) throws Exception;

        void save(String why) throws Exception;
    }

    static Names names;
    static Steps steps, poke;
    static Teller teller;
    static Pulse pulse;
    static boolean loose;

    private static Reach of;
    private static Object mc, world;
    private static int menu;
    /** Ticks since the world is there; the first whole one is 1. */
    private static long at = -1;
    private static boolean failed, told;

    private Drive() {
    }

    /** The tick of the scenario, -1 before the world is there. */
    static long at() {
        return at;
    }

    public static void begin(Object game) {
        try {
            if (of == null) {
                names.loader = game.getClass().getClassLoader();
                of = new Reach(names);
                mc = game;
                Dice.game = Thread.currentThread();
                if (pulse != null) pulse.of = of;
                if (teller instanceof Modded) ((Modded) teller).find();
            }
            Dice.ticks++;
            Object now = of.mcWorld.get(mc);
            if (now == null) {
                if (at < 0 && of.titleScreen.isInstance(of.mcScreen.get(mc)) && ++menu == 20) start();
                return;
            }
            world = now;
            at++;
            if (of.mcPlayer.get(mc) == null) return;
            if (!told && !steps.at(at).isEmpty()) {
                told = true;
                if (teller != null) teller.scenario(steps, !loose);
            }
            for (Steps.Step s : steps.at(at)) {
                long id = teller == null ? 0 : teller.step(s.toString(), at);
                run(s, id);
                if (teller != null) teller.stepEnds();
            }
            if (poke != null) for (Steps.Step s : poke.at(at)) run(s, 0); // nobody is told
        } catch (Throwable t) {
            stop(t);
        }
    }

    private static void start() throws Exception {
        at = 0;
        Object options = of.mcOptions.get(mc);
        of.fps.setInt(options, 0); // otherwise chunks are drawn for as long as there is time
        of.view.setInt(options, steps.view);
        of.difficulty.setInt(options, steps.difficulty);
        of.nextId.setInt(null, 0);
        Dice.begin(steps.seed);
        of.mcInteraction.set(mc, of.newInteraction.newInstance(mc));
        of.startGame.invoke(mc, "bbx-test", "bbx-test", steps.seed);
        of.setScreen.invoke(mc, new Object[]{null});
        at = 0;
    }

    /** At the end of a tick. */
    public static void end(Object game) {
        try {
            if (at > 0 && pulse != null && of.mcPlayer.get(mc) != null) pulse.beat(at, of.mcWorld.get(mc), of.mcPlayer.get(mc));
        } catch (Throwable t) {
            stop(t);
        }
    }

    /** World.tick begins: the game has just said again whether mobs may appear. */
    public static void world(Object world) {
        if (steps.mobs || of == null) return;
        try {
            of.monsters.setBoolean(world, false);
            of.animals.setBoolean(world, false);
        } catch (Throwable t) {
            stop(t);
        }
    }

    /** The timer has worked out how many ticks this frame has: always one. */
    public static void advanced(Object timer) {
        if (of == null) return;
        try {
            of.ticksThisFrame.setInt(timer, 1);
            of.partialTick.setFloat(timer, 1);
        } catch (Throwable t) {
            stop(t);
        }
    }

    /** A run that has lost its way is worth nothing: it ends here, loudly. */
    private static void stop(Throwable t) {
        if (failed) return;
        failed = true;
        Throwable root = t instanceof java.lang.reflect.InvocationTargetException && t.getCause() != null ? t.getCause() : t;
        Agent.say("FAILED scenario " + steps.name + " at " + at + ": " + root);
        root.printStackTrace(System.out);
        Runtime.getRuntime().halt(4);
    }

    // ---- the steps

    private static void run(Steps.Step s, long id) throws Exception {
        Object player = of.mcPlayer.get(mc);
        switch (s.command) {
            case "fill":
                for (int x = s.whole(0); x <= s.whole(3); x++) for (int y = s.whole(1); y <= s.whole(4); y++) for (int z = s.whole(2); z <= s.whole(5); z++) {
                    of.setBlock.invoke(world, x, y, z, s.whole(6), s.args.length > 7 ? s.whole(7) : 0);
                }
                break;
            case "block":
                of.setBlock.invoke(world, s.whole(0), s.whole(1), s.whole(2), s.whole(3), s.args.length > 4 ? s.whole(4) : 0);
                break;
            case "place":
                for (Field v : Arrays.asList(of.vx, of.vy, of.vz)) v.setDouble(player, 0);
                of.fall.setFloat(player, 0);
                // a hair above the floor: a hair below it the player falls straight through
                of.setPosition.invoke(player, s.number(0), s.number(1) + 1.63, s.number(2));
                if (teller != null && id != 0) teller.placed(id);
                break;
            case "velocity":
                of.vx.setDouble(player, s.number(0));
                of.vy.setDouble(player, s.number(1));
                of.vz.setDouble(player, s.number(2));
                break;
            case "push": // on top of what there is
                of.vx.setDouble(player, of.vx.getDouble(player) + s.number(0));
                of.vy.setDouble(player, of.vy.getDouble(player) + s.number(1));
                of.vz.setDouble(player, of.vz.getDouble(player) + s.number(2));
                break;
            case "look":
                of.yaw.setFloat(player, (float) s.number(0));
                of.yawBefore.setFloat(player, (float) s.number(0));
                of.pitch.setFloat(player, (float) s.number(1));
                of.pitchBefore.setFloat(player, (float) s.number(1));
                break;
            case "key":
                Feed.key(Feed.code(s.args[0]), s.down(1));
                break;
            case "mouse":
                Feed.mouse(s.args[0].equals("left") ? 0 : 1, s.down(1));
                break;
            case "health":
                of.health.setInt(player, s.whole(0));
                break;
            case "time":
                of.setTime.invoke(world, (long) s.whole(0));
                break;
            case "give":
                ((Object[]) of.slots.get(of.inventory.get(player)))[s.whole(0)] = of.newStack.newInstance(s.whole(1), s.whole(2), s.args.length > 3 ? s.whole(3) : 0);
                break;
            case "spawn":
                Object e = of.create.invoke(null, s.args[0], world);
                if (e == null) throw new IllegalArgumentException("the game has no entity " + s.args[0]);
                of.setAngles.invoke(e, s.number(1), s.number(2), s.number(3), 0F, 0F);
                of.spawn.invoke(world, e);
                break;
            case "clear":
                for (Object other : ((java.util.List<?>) of.entities.get(world)).toArray()) if (!of.playerType.isInstance(other)) of.markDead.invoke(other);
                break;
            case "truth":
                if (teller != null) teller.truth(s.whole(0));
                break;
            case "save":
                if (teller != null) teller.save(s.args[0]);
                break;
            case "menu":
                of.setWorld.invoke(mc, (Object) null); // what the button does in a single player world
                of.setScreen.invoke(mc, of.titleScreen.getDeclaredConstructor().newInstance());
                of.scheduleStop.invoke(mc);
                break;
            case "quit":
                of.scheduleStop.invoke(mc); // the loop calls this and nothing else when the window is closed
                break;
            case "end":
                if (teller != null) teller.save("end");
                if (pulse != null) pulse.close(world);
                if (Dice.draws != null) Dice.draws.close();
                // the pack leaves chunks unwritten when it quits, and two worlds on disk could not be compared
                of.saveWorld.invoke(world, true, null);
                of.scheduleStop.invoke(mc);
                break;
            default:
                throw new IllegalStateException(s.command);
        }
    }
}
