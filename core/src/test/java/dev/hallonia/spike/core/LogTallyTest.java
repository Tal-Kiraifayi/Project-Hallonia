package dev.hallonia.spike.core;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

/**
 * Issue 511: "a log counts once", and "dropped nothing" is said only of a log of which nothing came. Another plugin may
 * switch a log's drops off and drop the log itself.
 */
class LogTallyTest {
    /** 4 cut with the drops off, the plugin dropped all 4 itself, all picked up. Catches a log counted twice. */
    @Test
    void aLogThePluginDropsItselfCountsOnce() {
        LogTally tally = new LogTally(4, 4, 4, 0);
        assertEquals(4, tally.towardTheOrder());
        assertEquals(0, tally.droppedNothing());
        assertEquals(0, tally.leftLying());
    }

    /** The same with one of them out of reach: it lies there, so it did not drop nothing, and it is not brought. */
    @Test
    void aLogThePluginDroppedThatStillLiesIsLeftLying() {
        LogTally tally = new LogTally(4, 4, 3, 1);
        assertEquals(3, tally.towardTheOrder());
        assertEquals(0, tally.droppedNothing());
        assertEquals(1, tally.leftLying());
    }

    /** A wood that never drops anything would be felled whole if its logs did not count. */
    @Test
    void aLogOfWhichNothingCameCounts() {
        LogTally tally = new LogTally(4, 4, 0, 0);
        assertEquals(4, tally.towardTheOrder());
        assertEquals(4, tally.droppedNothing());
        assertEquals(0, tally.leftLying());
    }

    /** 2 with drops, of which 1 is lost, and 2 of which nothing came. */
    @Test
    void someOfEachAreToldApart() {
        LogTally tally = new LogTally(4, 2, 1, 1);
        assertEquals(3, tally.towardTheOrder());
        assertEquals(2, tally.droppedNothing());
        assertEquals(1, tally.leftLying());
    }

    /** No plugin: as before the change, whatever lies there. */
    @Test
    void withTheDropsOnNoneDroppedNothing() {
        LogTally tally = new LogTally(4, 0, 1, 0);
        assertEquals(1, tally.towardTheOrder());
        assertEquals(0, tally.droppedNothing());
        assertEquals(3, tally.leftLying());
    }

    /** It picks up logs it did not cut as well: no count falls below 0. */
    @Test
    void strayLogsPickedUpTakeNoCountBelowNothing() {
        LogTally tally = new LogTally(4, 4, 7, 2);
        assertEquals(7, tally.towardTheOrder());
        assertEquals(0, tally.droppedNothing());
        assertEquals(0, tally.leftLying());
    }
}
