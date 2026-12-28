package blackbox.agent;

import org.junit.jupiter.api.Test;

import java.util.Arrays;

import static org.junit.jupiter.api.Assertions.*;

class StepsTest {
    @Test
    void theWorldAndTheSteps() {
        Steps s = Steps.of("x", Arrays.asList("# a remark", "world seed 7", "world mobs no", "at 5 place 1 2 3 # there", "at 5 key forward down"));
        assertEquals(7, s.seed);
        assertFalse(s.mobs);
        assertEquals("[place 1 2 3, key forward down]", s.at(5).toString());
        assertTrue(s.at(6).isEmpty());
    }

    @Test
    void whatIsNotUnderstoodIsSaid() {
        for (String wrong : new String[]{"at 5 fly 1", "at 5 place 1 2", "place 1 2 3", "at x end"}) {
            assertTrue(assertThrows(IllegalArgumentException.class, () -> Steps.of("x", Arrays.asList(wrong))).getMessage().contains("line 1"), wrong);
        }
        assertThrows(IllegalArgumentException.class, () -> Steps.of("x", Arrays.asList("world mood good")));
    }

    @Test
    void theSameAgainAndAgain() {
        Steps s = Steps.of("x", Arrays.asList("repeat m 2", "repeat n 3", "at 20+35*n+200*m place -1*n 100-1*n 3.6+0.05*n", "done", "at 100+200*m health 20", "done", "at 9 end"));
        assertEquals("[place 0 100 3.6]", s.at(20).toString());
        assertEquals("[place -2 98 3.7]", s.at(90).toString());
        assertEquals("[place -1 99 3.65]", s.at(255).toString());
        assertEquals("[health 20]", s.at(300).toString());
        assertEquals("[end]", s.at(9).toString());
        for (String[] wrong : new String[][]{{"repeat n 3", "at 5 end"}, {"repeat n", "done"}, {"done"}, {"at 5*n end"}, {"repeat n 2", "repeat n 2", "done", "done"}}) {
            assertThrows(IllegalArgumentException.class, () -> Steps.of("x", Arrays.asList(wrong)), String.join("; ", wrong));
        }
    }

    @Test
    void aRemarkIsNoOtherScenario() {
        assertEquals(Steps.of("x", Arrays.asList("at 5 end")).print, Steps.of("x", Arrays.asList("# why", "at  5 end  ")).print);
        assertNotEquals(Steps.of("x", Arrays.asList("at 5 end")).print, Steps.of("x", Arrays.asList("at 6 end")).print);
    }

    @Test
    void everyPlaceDrawsItsOwnNumbers() {
        assertEquals(Dice.mix("World.<init>", 0), Dice.mix("World.<init>", 0));
        assertNotEquals(Dice.mix("World.<init>", 0), Dice.mix("World.<init>", 1));
        assertNotEquals(Dice.mix("World.<init>", 0), Dice.mix("Item.<clinit>", 0));
    }
}
