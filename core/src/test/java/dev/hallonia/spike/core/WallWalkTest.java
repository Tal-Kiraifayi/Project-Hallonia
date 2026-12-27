package dev.hallonia.spike.core;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.hallonia.spike.core.WallWalk.Decision;
import dev.hallonia.spike.core.WallWalk.Facts;
import dev.hallonia.spike.core.WallWalk.Kind;
import org.junit.jupiter.api.Test;

/** Which outcome a walk over a wall's stub stands for (issue #471). */
class WallWalkTest {
    private static final Facts STOOD = new Facts(true, true, 0.5, true, true, 0);
    private static final Facts HELD = new Facts(false, false, 0.0, true, true, 30);

    private static Decision decide(boolean room, Facts facts) {
        return WallWalk.decide(room, facts);
    }

    @Test
    void acrossWithAStandingSampleAndRoomPasses() {
        assertEquals(Kind.PASS, decide(true, STOOD).kind());
    }

    @Test
    void acrossWithAStandingSampleAndNoRoomFails() {
        assertEquals(Kind.FAIL, decide(false, STOOD).kind());
    }

    @Test
    void acrossWithoutAStandingSampleCannotBeStaged() {
        Decision decision = decide(true, new Facts(true, false, 0.5, true, true, 0));
        assertEquals(Kind.CANNOT_STAGE, decision.kind());
        assertTrue(decision.why().contains("never stood on the post"));
    }

    @Test
    void aJumpFailsWhateverElseHolds() {
        assertEquals(Kind.FAIL, decide(true, new Facts(true, true, 0.66, true, true, 0)).kind());
        assertEquals(Kind.PASS, decide(true, new Facts(true, true, 0.64, true, true, 0)).kind());
    }

    @Test
    void theJumpLimitIsTheStepPlusTheToleranceExactly() {
        double limit = WallWalk.STEP_HEIGHT + WallWalk.TOLERANCE;
        assertEquals(Kind.PASS, decide(true, new Facts(true, true, limit, true, true, 0)).kind());
        assertEquals(Kind.FAIL, decide(true, new Facts(true, true, Math.nextUp(limit), true, true, 0)).kind());
    }

    @Test
    void acrossByABodyWhoseAgeStoodStillCannotBeStaged() {
        assertEquals(Kind.CANNOT_STAGE, decide(true, new Facts(true, true, 0.5, false, true, 0)).kind());
    }

    @Test
    void aBodyWhoseAgeStoodStillCannotBeStaged() {
        assertEquals(Kind.CANNOT_STAGE, decide(false, new Facts(false, false, 0.0, false, true, 30)).kind());
    }

    @Test
    void stoppedAtThePostForLongEnoughAgreesWithNoRoom() {
        assertEquals(Kind.PASS, decide(false, HELD).kind());
        assertEquals(Kind.FAIL, decide(true, HELD).kind());
    }

    @Test
    void notMovingAwayFromTheStartIsNotStopped() {
        assertEquals(Kind.CANNOT_STAGE, decide(false, new Facts(false, false, 0.0, true, false, 100)).kind());
    }

    @Test
    void heldTooBrieflyIsNotStopped() {
        assertEquals(Kind.CANNOT_STAGE, decide(false, new Facts(false, false, 0.0, true, true, 19)).kind());
        assertEquals(Kind.PASS, decide(false, new Facts(false, false, 0.0, true, true, 20)).kind());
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
