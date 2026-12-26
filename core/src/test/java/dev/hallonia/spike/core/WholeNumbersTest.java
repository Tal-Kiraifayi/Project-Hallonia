package dev.hallonia.spike.core;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

/**
 * The one rule both settings readers use for a whole number in a range, the loop's rule as it stood: a whole number is
 * an Integer, Long, Short or Byte as the file loaded it; a number with a fraction, a text or a list is not, even if it
 * reads as one; both ends of the range are in it.
 */
class WholeNumbersTest {
    @Test
    void eachWholeTypeAtEachEndIsInTheRange() {
        assertTrue(WholeNumbers.isInRange(0, 0, 1440));
        assertTrue(WholeNumbers.isInRange(1440L, 0, 1440));
        assertTrue(WholeNumbers.isInRange((short) 5, 5, 45));
        assertTrue(WholeNumbers.isInRange((byte) 45, 5, 45));
    }

    @Test
    void oneBeyondEitherEndIsNot() {
        assertFalse(WholeNumbers.isInRange(-1, 0, 1440));
        assertFalse(WholeNumbers.isInRange(1441, 0, 1440));
        assertFalse(WholeNumbers.isInRange(Long.MAX_VALUE, 0, 1440));
    }

    @Test
    void whatIsNotAWholeNumberIsNot() {
        assertFalse(WholeNumbers.isInRange(30.0, 0, 1440));
        assertFalse(WholeNumbers.isInRange("30", 0, 1440));
        assertFalse(WholeNumbers.isInRange(true, 0, 1440));
        assertFalse(WholeNumbers.isInRange(List.of(30), 0, 1440));
        assertFalse(WholeNumbers.isInRange(Map.of("a", 30), 0, 1440));
        assertFalse(WholeNumbers.isInRange(null, 0, 1440));
    }

    /**
     * WholeNumbers.java:5-6: a Long counts, and both ends of the range are in it. 4294967296 is 2^32: narrowed to an
     * int it would be 0, which is inside [0, 1].
     */
    @Test
    void aLongBeyondAnIntIsComparedAsALongNotNarrowed() {
        assertFalse(WholeNumbers.isInRange(4294967296L, 0, 1));
        assertTrue(WholeNumbers.isInRange(4294967296L, 4294967296L, 4294967296L));
    }
}
