package dev.hallonia.spike.core;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.List;
import java.util.Map;
import java.util.OptionalDouble;
import org.junit.jupiter.api.Test;

/** Expectations: the stored-record page, section 5: over the bound, the heaviest stack goes first, until it fits. */
class RecordBoundTest {
    private static CompanionRecord packOf(Map<Integer, byte[]> slots) {
        return new CompanionRecord(slots, List.of(), List.of(), 20, 5.0, OptionalDouble.empty());
    }

    @Test
    void aRecordThatFitsGivesNothingBack() {
        assertEquals(List.of(), RecordBound.slotsToGiveBack(packOf(Map.of(0, new byte[50], 1, new byte[50])), 100));
    }

    @Test
    void theHeaviestGoesFirstUntilItFits() {
        CompanionRecord record = packOf(Map.of(0, new byte[30], 1, new byte[90], 2, new byte[60], 3, new byte[10]));
        assertEquals(List.of(1), RecordBound.slotsToGiveBack(record, 110));
        assertEquals(List.of(1, 2), RecordBound.slotsToGiveBack(record, 50));
    }

    @Test
    void equalWeightsGoLowestSlotFirst() {
        assertEquals(List.of(4), RecordBound.slotsToGiveBack(packOf(Map.of(9, new byte[40], 4, new byte[40])), 60));
    }

    @Test
    void unreadBytesCountAndAreNeverGiven() {
        CompanionRecord record = new CompanionRecord(Map.of(0, new byte[40]), List.of(),
                List.of(new CompanionRecord.Unread(5, new byte[80])), 20, 5.0, OptionalDouble.empty());
        assertEquals(List.of(0), RecordBound.slotsToGiveBack(record, 100));
    }
}
