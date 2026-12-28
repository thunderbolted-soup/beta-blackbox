package blackbox.core;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.Function;

/**
 * The records of a world in the order they act, and copies of the state on the way: to be at any tick, one takes the copy
 * before it and plays the rest. A copy shares everything big with the others.
 */
final class Frames {
    /** In ticks, for a recording of a usual length; a long one has them further apart. */
    static int EVERY = 200;
    static int MOST = 128;

    /** Steps that know by themselves how many of them there are up to the end of a tick. */
    interface Timed {
        int until(long tick);
    }

    static final class Frame {
        final int step;
        final WorldState state;

        Frame(int step, WorldState state) {
            this.step = step;
            this.state = state;
        }
    }

    final List<WorldLog.Step> steps;
    private final Function<Body.Print, Body> bodies;
    private final List<Frame> all = new ArrayList<>();
    private int every = EVERY;
    private long due = Long.MIN_VALUE;

    Frames(List<WorldLog.Step> steps, Map<Body.Print, Body> bodies) {
        this(steps, bodies::get);
    }

    Frames(List<WorldLog.Step> steps, Function<Body.Print, Body> bodies) {
        this.steps = steps;
        this.bodies = bodies;
    }

    List<Frame> all() {
        return all;
    }

    /** Plays all of it once, for somebody who has not done so. */
    Frames walk() {
        WorldState s = new WorldState();
        for (int i = 0; i < steps.size(); i++) {
            pass(i, s);
            play(i, s);
        }
        return this;
    }

    /** Somebody who plays all of it has the state from before this step. */
    void pass(int step, WorldState state) {
        long tick = steps.get(step).tick;
        if (tick < due) return;
        all.add(new Frame(step, state.copy(true)));
        if (all.size() > MOST) {
            for (int i = all.size() / 2; i > 0; i--) all.remove(i * 2 - 1);
            every *= 2;
        }
        due = tick + every;
    }

    void play(int step, WorldState state) {
        state.play(steps.get(step), bodies);
    }

    /** The number of steps up to the end of a tick. */
    int until(long tick) {
        if (steps instanceof Timed) return ((Timed) steps).until(tick);
        int low = 0, high = steps.size();
        while (low < high) {
            int mid = (low + high) >>> 1;
            if (steps.get(mid).tick <= tick) low = mid + 1;
            else high = mid;
        }
        return low;
    }

    /** The last copy before this step, or null. It is not to be played on: take {@link WorldState#copy}. */
    Frame before(int step) {
        int low = 0, high = all.size();
        while (low < high) {
            int mid = (low + high) >>> 1;
            if (all.get(mid).step <= step) low = mid + 1;
            else high = mid;
        }
        return low == 0 ? null : all.get(low - 1);
    }

    /** The state at the end of a tick, for whoever asks once. */
    WorldState at(long tick) {
        int to = until(tick);
        Frame from = before(to);
        WorldState state = from == null ? new WorldState() : from.state.copy(true);
        for (int i = from == null ? 0 : from.step; i < to; i++) play(i, state);
        return state;
    }

    int size() {
        return all.size();
    }
}
