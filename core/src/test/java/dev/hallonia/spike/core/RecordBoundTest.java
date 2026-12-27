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
        CompanionRecord fits = packOf(Map.of(0, new byte[50], 1, new byte[50]));
        assertEquals(List.of(), RecordBound.slotsToGiveBack(fits, 100).slots());
    }

    @Test
    void theHeaviestGoesFirstUntilItFits() {
        CompanionRecord record = packOf(Map.of(0, new byte[30], 1, new byte[90], 2, new byte[60], 3, new byte[10]));
        assertEquals(List.of(1), RecordBound.slotsToGiveBack(record, 110).slots());
        assertEquals(List.of(1, 2), RecordBound.slotsToGiveBack(record, 50).slots());
    }

    @Test
    void equalWeightsGoLowestSlotFirst() {
        CompanionRecord equal = packOf(Map.of(9, new byte[40], 4, new byte[40]));
        assertEquals(List.of(4), RecordBound.slotsToGiveBack(equal, 60).slots());
    }

    @Test
    void unreadBytesAreNeverGivenAndNeverPushAnItemOut() {
        CompanionRecord record = new CompanionRecord(Map.of(0, new byte[40]), List.of(),
                List.of(new CompanionRecord.Unread(5, new byte[80])), 20, 5.0, OptionalDouble.empty());
        RecordBound.Overflow overflow = RecordBound.slotsToGiveBack(record, 100);
        assertEquals(List.of(), overflow.slots());
        assertEquals(20, overflow.stillOver());
    }

    @Test
    void aHeavyBesideItemIsRankedWithTheSlotsAndAloneGoesWhileTheRestFits() {
        Map<Integer, byte[]> slots = new java.util.TreeMap<>();
        for (int slot = 0; slot < 42; slot++) {
            slots.put(slot, new byte[10]);
        }
        CompanionRecord record = new CompanionRecord(slots, List.of(new byte[200]), List.of(), 20, 5.0,
                OptionalDouble.empty());
        RecordBound.Overflow overflow = RecordBound.slotsToGiveBack(record, 500);
        assertEquals(List.of(), overflow.slots());
        assertEquals(List.of(0), overflow.beside());
        assertEquals(0, overflow.stillOver());
    }

    @Test
    void readableItemsAreTrimmedForTheirOwnSizeWhateverIsUnread() {
        CompanionRecord record = new CompanionRecord(Map.of(0, new byte[70], 1, new byte[60]), List.of(),
                List.of(new CompanionRecord.Unread(5, new byte[150])), 20, 5.0, OptionalDouble.empty());
        RecordBound.Overflow overflow = RecordBound.slotsToGiveBack(record, 100);
        assertEquals(List.of(0), overflow.slots());
        assertEquals(110, overflow.stillOver());
    }
}
