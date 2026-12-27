package dev.hallonia.spike.core;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import org.junit.jupiter.api.Test;

/** What a walk over a wall's stub must show (issue #471). */
class WallWalkTest {
    @Test
    void roomAndStoodAndAcrossIsNoFailure() {
        assertTrue(WallWalk.failures(true, true, true, 0.5).isEmpty());
    }

    @Test
    void noRoomFailsWhateverTheBodyDid() {
        assertEquals(List.of("the sweep says no room"), WallWalk.failures(false, true, true, 0.5));
    }

    @Test
    void aBodyThatDidNotComeAcrossFails() {
        assertEquals(List.of("the body never stood on the post", "the body did not come across"),
                WallWalk.failures(true, false, false, 0.0));
    }

    @Test
    void acrossWithoutStandingOnThePostFails() {
        assertEquals(List.of("the body never stood on the post"), WallWalk.failures(true, false, true, 0.0));
    }

    @Test
    void theJumpLimitIsTheStepPlusTheToleranceExactly() {
        double limit = WallWalk.STEP_HEIGHT + WallWalk.TOLERANCE;
        assertTrue(WallWalk.failures(true, true, true, limit).isEmpty());
        assertEquals(List.of("the body jumped"), WallWalk.failures(true, true, true, Math.nextUp(limit)));
    }

    @Test
    void theFootprintOverlapIsPositiveOnlyOverTheBox() {
        assertEquals(0.05, WallWalk.overlap(1.5, 1.0, 0.3, 1.25, 0.25, 1.75, 0.75), 1.0E-9);
        assertTrue(WallWalk.overlap(1.5, 0.6, 0.3, 1.25, 0.25, 1.75, 0.75) > 0);
        assertTrue(WallWalk.overlap(1.5, 1.2, 0.3, 1.25, 0.25, 1.75, 0.75) < 0);
        assertEquals(-0.1, WallWalk.overlap(1.5, 1.15, 0.3, 1.25, 0.25, 1.75, 0.75), 1.0E-9);
    }

    @Test
    void theTopIsMetWithinAFifthOfTheTolerance() {
        assertTrue(WallWalk.isAtTheTop(0.5, 0.5));
        assertTrue(WallWalk.isAtTheTop(0.495, 0.5));
        assertTrue(!WallWalk.isAtTheTop(0.45, 0.5));
    }
}
