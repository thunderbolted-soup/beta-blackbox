package blackbox.core;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.Locale;
import java.util.Random;
import org.junit.jupiter.api.Test;

class FixedTest {
    @Test
    void sameAsFormat() {
        Random random = new Random(3);
        double[] odd = {0, -0.0, 0.00049, -0.0001, 0.9999, 0.99996, 12, -7.05, 1e20, Double.NaN, Double.NEGATIVE_INFINITY, 0.1 + 0.2, 999.9999};
        for (int i = 0; i < 200_000; i++) {
            double v = i < odd.length ? odd[i] : (random.nextDouble() - 0.5) * Math.pow(10, random.nextInt(12) - 4);
            for (int digits = 0; digits <= 4; digits++) {
                assertEquals(String.format(Locale.ROOT, "%." + digits + "f", v), Fixed.append(new StringBuilder(), v, digits).toString());
            }
        }
    }
}
