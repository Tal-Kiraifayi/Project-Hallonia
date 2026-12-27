package dev.hallonia.spike.core;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

/**
 * Expectations: the stored-record page, section 5. The file's one limit is for a byte array: 16,777,216 bytes or more
 * makes the player's file unreadable. The bound of 1,048,576 for the sum cuts nothing: it is what the doors ask.
 */
class RecordBoundTest {
    private static final long BOUND = 1_048_576;

    @Test
    void theNumbersAreThePagesAndTheArrayLimitIs16Mebibytes() {
        assertEquals(1_048_576, RecordBound.BYTES);
        assertEquals(16 * 1024 * 1024, RecordBound.ARRAY_LIMIT);
    }

    @Test
    void anArrayOneByteUnderTheLimitCanBeStoredAndOneAtTheLimitCannot() {
        assertTrue(RecordBound.storable(new byte[RecordBound.ARRAY_LIMIT - 1]));
        assertFalse(RecordBound.storable(new byte[RecordBound.ARRAY_LIMIT]));
        assertTrue(RecordBound.storable(new byte[0]));
    }

    @Test
    void aRowCostsItsBytesAndItsFraming() {
        assertEquals(96 + 1_000, RecordBound.rowCost(1_000));
        assertEquals(96L + Integer.MAX_VALUE, RecordBound.rowCost(Integer.MAX_VALUE));
    }

    @Test
    void aMoveThatLeavesTheRecordSmallerIsAlwaysAllowedOverTheBoundToo() {
        assertTrue(RecordBound.doorTakes(2_000_000, 1_999_999, true, BOUND));
        assertTrue(RecordBound.doorTakes(2_000_000, 1_999_999, false, BOUND));
    }

    @Test
    void aMoveThatLeavesItAsLargeIsAllowedOverTheBoundToo() {
        assertTrue(RecordBound.doorTakes(2_000_000, 2_000_000, true, BOUND));
        assertTrue(RecordBound.doorTakes(2_000_000, 2_000_000, false, BOUND));
    }

    @Test
    void aMoveThatMakesItLargerIsAllowedUpToTheBoundAndNoFurther() {
        assertTrue(RecordBound.doorTakes(1_000_000, BOUND, true, BOUND));
        assertFalse(RecordBound.doorTakes(1_000_000, BOUND + 1, true, BOUND));
    }

    @Test
    void aMoveThatMakesItLargerIsRefusedWhileAPartCannotBeMeasured() {
        assertFalse(RecordBound.doorTakes(10, 11, false, BOUND));
    }

    @Test
    void aMoveFromOverTheBoundToStillOverButSmallerIsAllowed() {
        assertTrue(RecordBound.doorTakes(BOUND + 500, BOUND + 100, true, BOUND));
        assertFalse(RecordBound.doorTakes(BOUND + 500, BOUND + 501, true, BOUND));
    }
}
