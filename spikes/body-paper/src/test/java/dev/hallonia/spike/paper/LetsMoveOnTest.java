package dev.hallonia.spike.paper;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

/**
 * The stored-record page, section 10.4: an item moves only on a write that is held. One that was skipped is no success
 * in a live record; a shadow never holds a move back.
 */
class LetsMoveOnTest {
    @Test
    void aLiveRecordLetsAMoveGoOnOnlyWhenTheWriteIsHeld() {
        OwnerRecords live = new LiveRecords(null, SavingSetting.PLAYERS_ARE_SAVED);
        for (WriteOutcome before : WriteOutcome.values()) {
            assertEquals(before == WriteOutcome.HELD, live.letsMoveOn(before), before.name());
        }
    }

    @Test
    void aShadowHoldsNoMoveBack() {
        OwnerRecords shadow = new ShadowRecords(null);
        for (WriteOutcome before : WriteOutcome.values()) {
            assertTrue(shadow.letsMoveOn(before), before.name());
        }
    }
}
