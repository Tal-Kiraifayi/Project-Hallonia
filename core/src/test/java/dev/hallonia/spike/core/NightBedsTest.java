package dev.hallonia.spike.core;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

/** Which beds are still tried on a night: a failed bed closes only itself, four end a round, a new night knows none. */
class NightBedsTest {
    private final NightBeds beds = new NightBeds();

    private static Cell bed(int x) {
        return new Cell(x, 64, 0);
    }

    @Test
    void aBedThatFailedClosesOnlyItself() {
        assertFalse(beds.hasFailedOne());
        beds.failed(bed(1));
        assertFalse(beds.isOpen(bed(1)));
        assertTrue(beds.isOpen(bed(2)), "the others are still tried");
        assertTrue(beds.hasFailedOne());
        assertFalse(beds.isRoundOver());
    }

    @Test
    void fourBedsThatFailedEndTheRoundWhateverTheReason() {
        beds.failed(bed(1));
        beds.closeForTheNight(bed(2));
        beds.failed(bed(3));
        beds.failed(bed(3));
        assertFalse(beds.isRoundOver(), "three beds, one of them named twice");
        beds.closeForTheNight(bed(4));
        assertTrue(beds.isRoundOver());
    }

    @Test
    void aNewRoundTriesAgainWhatFailedButNotABedWithNoWay() {
        beds.failed(bed(1));
        beds.closeForTheNight(bed(2));
        beds.newRound();
        assertTrue(beds.isOpen(bed(1)), "the monster may have gone");
        assertFalse(beds.isOpen(bed(2)), "there was no way to it");
        assertFalse(beds.hasFailedOne(), "none in this round");
        assertFalse(beds.isRoundOver());
    }

    /** The four nearest cannot be reached: they are left out of the next round, and do not use up its four tries. */
    @Test
    void fourBedsWithNoWayDoNotKeepItFromAFifth() {
        for (int x = 1; x <= NightBeds.MOST_TRIED; x++) {
            beds.closeForTheNight(bed(x));
        }
        assertTrue(beds.isRoundOver());
        beds.newRound();
        assertFalse(beds.isRoundOver());
        assertFalse(beds.isOpen(bed(1)));
        assertTrue(beds.isOpen(bed(5)));
    }

    @Test
    void theNextNightKnowsNothingOfThisOne() {
        beds.failed(bed(1));
        beds.closeForTheNight(bed(2));
        beds.forget();
        assertTrue(beds.isOpen(bed(1)));
        assertTrue(beds.isOpen(bed(2)));
        assertFalse(beds.hasFailedOne());
    }
}
