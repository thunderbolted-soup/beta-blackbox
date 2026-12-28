package blackbox.core;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class InTheWayTest {
    private static final double[] FEET = {0.2, 1, 0.2, 0.8, 2.8, 0.8}, FLOOR_AND_WALL = {0, 0, 0, 1, 1, 1, 1, 1, 0, 2, 2, 0.5};

    private static String told(double x, double y, double z) {
        return InTheWay.told(InTheWay.blockers(FEET, new double[]{x, y, z}, FLOOR_AND_WALL, 2), i -> i == 0 ? "floor" : "wall");
    }

    @Test
    void namesWhatStoppedEachAxisInTheOrderOfTheGame() {
        assertEquals("y:floor x:wall", told(0.5, -0.08, 0));
        assertEquals("y:floor", told(0.1, -0.08, 0)); // the wall is further than that
        assertEquals("none", told(-0.1, 0.4, 0));
    }

    @Test
    void aWholeBlockHasNoShape() {
        assertEquals("", InTheWay.shape(FLOOR_AND_WALL, 0));
        assertEquals("[0,0,0..1,1,0.5000]", InTheWay.shape(FLOOR_AND_WALL, 1));
    }
}
