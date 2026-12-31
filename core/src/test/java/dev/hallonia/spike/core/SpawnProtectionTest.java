package dev.hallonia.spike.core;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/** Expected values: the game's rule as {@link SpawnProtection} states it, the greater of the two distances. */
class SpawnProtectionTest {
    private static final SpawnProtection AROUND = new SpawnProtection(100, -40, 16);

    /** The edge is protected, one column further is not, and the corner is protected as the middle of a side is. */
    @ParameterizedTest
    @CsvSource({"100,-40,true", "116,-40,true", "117,-40,false", "84,-40,true", "83,-40,false", "100,-24,true",
            "100,-23,false", "100,-56,true", "100,-57,false", "116,-24,true", "84,-56,true", "117,-24,false",
            "116,-23,false"})
    void isASquareWithItsEdge(int x, int z, boolean covered) {
        assertEquals(covered, AROUND.covers(x, z));
    }

    /** "A radius of 0 or less protects nothing", not even the spawn's own column. */
    @ParameterizedTest
    @CsvSource({"0", "-1"})
    void noRadiusProtectsNothing(int radius) {
        assertFalse(new SpawnProtection(0, 0, radius).covers(0, 0));
    }

    /** Only a player who is no operator, on a server that has one, and only within the square. */
    @Test
    void refusesOnlyANonOperatorOnAServerWithOperators() {
        assertTrue(AROUND.refuses(100, -40, true, false));
        assertFalse(AROUND.refuses(100, -40, true, true), "an operator");
        assertFalse(AROUND.refuses(100, -40, false, false), "a server without operators");
        assertFalse(AROUND.refuses(117, -40, true, false), "outside");
    }
}
