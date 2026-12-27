package dev.hallonia.spike.core;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.hallonia.spike.core.RecordBound.DoorAnswer;
import java.util.List;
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

    /** The record's keys and empty lists with a mark, in the file's own format. Fails if FIXED is too small for them. */
    @Test
    void whatIsFixedHasRoomForOurKeysAndTheSixtyBytesOfAMark() {
        byte[] mark = NbtBytes.join(NbtBytes.byteArray("hallonia:mark", new byte[SavedMark.RANDOM_LENGTH]),
                NbtBytes.intNumber("hallonia:mark_try", 1));
        assertEquals(60, mark.length);
        byte[] record = NbtBytes.compound("hallonia:companion",
                NbtBytes.intNumber("hallonia:format", 1),
                NbtBytes.list("hallonia:slots", NbtBytes.COMPOUND),
                NbtBytes.list("hallonia:beside", NbtBytes.COMPOUND),
                NbtBytes.list("hallonia:unread", NbtBytes.COMPOUND),
                NbtBytes.intNumber("hallonia:food", 20),
                NbtBytes.entry(NbtBytes.DOUBLE, "hallonia:saturation", NbtBytes.int64(0)),
                NbtBytes.entry(NbtBytes.DOUBLE, "hallonia:health", NbtBytes.int64(0)),
                mark);
        assertTrue(record.length <= RecordBound.FIXED, "they take " + record.length);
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

    // Section 10.4, the door's rule 2: the whole live record, with what cannot be read and what a newer version keeps.

    @Test
    void whatIsKeptCountsAsRowsAndWhatANewerVersionKeepsAsItIsMeasured() {
        RecordBound.Kept kept = RecordBound.Kept.of(List.of(new CompanionRecord.Unread(3, new byte[100]),
                new CompanionRecord.Unread(CompanionRecord.BESIDE, new byte[50])), () -> 7L);
        assertEquals(new RecordBound.Kept(96 + 100 + 96 + 50 + 7, true), kept);
    }

    @Test
    void whatCannotBeMeasuredIsSaidAndIsNoProofOfRoom() {
        RecordBound.Kept kept = RecordBound.Kept.of(List.of(new CompanionRecord.Unread(3, new byte[100])), () -> {
            throw new IllegalStateException("cannot be measured");
        });
        assertEquals(new RecordBound.Kept(96 + 100, false), kept);
        assertEquals(DoorAnswer.KEPT_FILLS_IT, RecordBound.doorAnswers(10, 11, kept, BOUND));
        assertEquals(DoorAnswer.TAKES, RecordBound.doorAnswers(10, 10, kept, BOUND), "as large as before");
        assertEquals(DoorAnswer.TAKES, RecordBound.doorAnswers(10, 9, kept, BOUND), "smaller");
    }

    @Test
    void theDoorSaysWhetherTheItemIsTooHeavyOrTheKeptPartFillsTheRecord() {
        RecordBound.Kept kept = new RecordBound.Kept(500, true);
        assertEquals(DoorAnswer.TAKES, RecordBound.doorAnswers(1_000, BOUND - 500, kept, BOUND), "the exact bound");
        assertEquals(DoorAnswer.KEPT_FILLS_IT, RecordBound.doorAnswers(1_000, BOUND - 499, kept, BOUND));
        assertEquals(DoorAnswer.KEPT_FILLS_IT, RecordBound.doorAnswers(1_000, BOUND, kept, BOUND));
        assertEquals(DoorAnswer.TOO_HEAVY, RecordBound.doorAnswers(1_000, BOUND + 1, kept, BOUND));
    }

    @Test
    void withNothingKeptTheDoorAnswersAsForThePackAlone() {
        assertEquals(DoorAnswer.TAKES, RecordBound.doorAnswers(1_000, BOUND, RecordBound.Kept.NOTHING, BOUND));
        assertEquals(DoorAnswer.TOO_HEAVY, RecordBound.doorAnswers(1_000, BOUND + 1, RecordBound.Kept.NOTHING, BOUND));
    }
}
