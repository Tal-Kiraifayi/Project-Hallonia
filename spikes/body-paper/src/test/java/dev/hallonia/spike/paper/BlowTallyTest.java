package dev.hallonia.spike.paper;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

/** Expected values worked out by hand: the range is the server ticks 101 to 1300, both included. */
class BlowTallyTest {
    private static BlowTally ranged() {
        BlowTally tally = new BlowTally(2);
        tally.measuredFrom(101);
        tally.measuredTo(1300);
        return tally;
    }

    @Test
    void nothingCountsBeforeTheRangeIsGiven() {
        BlowTally tally = new BlowTally(1);
        tally.aimed(0, 50, false);
        tally.landed(0, 50, false);
        assertEquals(0, tally.taken(0));
        assertEquals(0, tally.landed(0));
    }

    @Test
    void aHitOfTheLastSettlingTickIsNotCountedAndOneOfTheFirstMeasuredTickIs() {
        BlowTally tally = ranged();
        tally.aimed(0, 100, false);
        assertEquals(0, tally.taken(0));
        tally.aimed(0, 101, false);
        assertEquals(1, tally.taken(0));
    }

    @Test
    void oneSettlingHitAndFourMeasuredOnesAreFourBlowsNotFive() {
        BlowTally tally = ranged();
        tally.aimed(0, 100, false);
        for (int tick : new int[] {101, 400, 900, 1300}) {
            tally.aimed(0, tick, false);
        }
        assertEquals(4, tally.taken(0));
    }

    @Test
    void aHitOfTheLastMeasuredTickCountsAndOneOfTheNextDoesNot() {
        BlowTally tally = ranged();
        tally.landed(1, 1300, false);
        assertEquals(1, tally.landed(1));
        tally.landed(1, 1301, false);
        assertEquals(1, tally.landed(1));
    }

    @Test
    void aCancelledBlowAimedAtACompanionIsAnAttemptAndNotABlowTaken() {
        BlowTally tally = ranged();
        tally.aimed(0, 200, true);
        tally.aimed(0, 201, false);
        assertEquals(2, tally.attempts(0));
        assertEquals(1, tally.taken(0));
    }

    @Test
    void aCancelledBlowOfACompanionIsNotABlowLanded() {
        BlowTally tally = ranged();
        tally.landed(0, 200, true);
        assertEquals(0, tally.landed(0));
    }
}
