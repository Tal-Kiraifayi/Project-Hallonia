package dev.hallonia.spike.core;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

/** Expectations: PartTrouble Javadoc, and the stop of an errand that keeps throwing in TickPartsChecks. */
class PartTroubleTest {
    private static final int LIMIT = 3;
    private final PartTrouble trouble = new PartTrouble(LIMIT);

    private void throwTimes(int times) {
        for (int i = 0; i < times; i++) {
            assertFalse(trouble.threw(), "throw " + (i + 1) + " is under the limit");
        }
    }

    @Test
    void answersTrueOnlyOnTheThrowThatReachesTheLimit() {
        throwTimes(LIMIT - 1);
        assertTrue(trouble.threw());
    }

    @Test
    void aCleanRunStartsTheCountAgain() {
        throwTimes(LIMIT - 1);
        trouble.ranClean();
        throwTimes(LIMIT - 1);
        assertTrue(trouble.threw());
    }

    @Test
    void notBeingTriedChangesNothing() {
        throwTimes(LIMIT - 1);
        // Ticks in which the part was not tried call nothing; the next throw is still the one that reaches the limit.
        assertTrue(trouble.threw());
    }

    @Test
    void afterReachingTheLimitItStartsAgain() {
        throwTimes(LIMIT - 1);
        assertTrue(trouble.threw());
        throwTimes(LIMIT - 1);
        assertTrue(trouble.threw());
    }

    @Test
    void forgetStartsTheCountAgain() {
        throwTimes(LIMIT - 1);
        trouble.forget();
        throwTimes(LIMIT - 1);
        assertTrue(trouble.threw());
    }

    @Test
    void aLimitUnderOneIsRefused() {
        assertThrows(IllegalArgumentException.class, () -> new PartTrouble(0));
    }
}
