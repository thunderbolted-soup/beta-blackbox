package blackbox.mod;

/** Added to the sections of the renderer, cubes of 16 blocks with a picture of their own. */
public interface DrawnSection {
    /** Kept here for {@link Renders}. */
    final class State {
        final int x, y, z;
        /** Asked to be built again: how often, since which tick, because of what. Null: it was not. */
        Asked asked, building;
        /** What it was built from, or null: from nothing but air, or by the game thread. */
        Seen seen;
        long builtAt = -1, event;
        int quads;
        /** To be compared with the world at this tick, or -1. */
        long due = -1;
        /** Something here or beside it was written after the copy for the picture was made: light, or blocks too. */
        boolean touched, blocks;
        /** It was found different once already, and it was told. */
        boolean suspect, told;

        /** Why it has to be built. */
        static final class Asked {
            int marks;
            long since, cause;
            String why;
        }

        public State(int x, int y, int z) {
            this.x = x;
            this.y = y;
            this.z = z;
        }
    }

    State blackbox$state();

    boolean blackbox$dirty();

    boolean blackbox$building();
}
