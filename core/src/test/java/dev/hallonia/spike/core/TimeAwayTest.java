package dev.hallonia.spike.core;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

/**
 * Expectations: the owner, 2026-12-07, on when "Ranger is too far away" is told (the loop contract, W3): only once the
 * companion has been gone with its area for 10 seconds, 200 of its own ticks counted from the tick it finds its body
 * gone; once for each time away; nothing for a time away that ends sooner.
 */
class TimeAwayTest {
    private final TimeAway timeAway = new TimeAway();

    /** The tick it finds its body gone, then {@code ticks} more ticks gone; true if the line was told on any of them. */
    private boolean goneFor(int ticks) {
        boolean told = timeAway.tick(true);
        for (int tick = 1; tick <= ticks; tick++) {
            told |= timeAway.tick(true);
        }
        return told;
    }

    @Test
    void theTenSecondsAre200Ticks() {
        assertEquals(200, TimeAway.TOO_FAR_AWAY_TICKS);
    }

    @Test
    void nothingAt199TicksGone() {
        assertFalse(goneFor(199));
    }

    @Test
    void toldAt200TicksGone() {
        assertFalse(goneFor(199));
        assertTrue(timeAway.tick(true));
    }

    @Test
    void notToldAgainLaterInTheSameTimeAway() {
        goneFor(200);
        for (int tick = 201; tick <= 1000; tick++) {
            assertFalse(timeAway.tick(true), "tick " + tick);
        }
    }

    @Test
    void backAt150ThenGoneAgainCountsFromNothing() {
        assertFalse(goneFor(150));
        assertFalse(timeAway.tick(false));
        assertFalse(goneFor(199));
        assertTrue(timeAway.tick(true));
    }

    @Test
    void toldAgainAfterASecondFullTenSeconds() {
        goneFor(200);
        timeAway.tick(false);
        assertFalse(goneFor(199));
        assertTrue(timeAway.tick(true));
    }

    @Test
    void nothingWhileItIsThere() {
        for (int tick = 0; tick <= 400; tick++) {
            assertFalse(timeAway.tick(false), "tick " + tick);
        }
    }
}
