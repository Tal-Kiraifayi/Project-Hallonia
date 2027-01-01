package dev.hallonia.spike.core;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

/**
 * Expectations: the owner, 2026-12-08: a hurt companion stays hurt when its area unloads and loads again. The health its
 * body had when it went is what the next body starts at, used once and then forgotten, and never more than the next
 * body's maximum. With nothing kept, a body starts at its maximum: the first body, a fresh one, and the return after
 * death.
 */
class KeptHealthTest {
    private final KeptHealth kept = new KeptHealth();

    @Test
    void withNothingKeptABodyStartsAtItsMaximum() {
        assertEquals(20.0, kept.startingHealth(20.0));
    }

    @Test
    void theHealthKeptIsWhatTheNextBodyStartsAt() {
        kept.keep(10.8);
        assertEquals(10.8, kept.startingHealth(20.0));
    }

    @Test
    void theHealthKeptIsUsedOnceThenForgotten() {
        kept.keep(10.8);
        kept.startingHealth(20.0);
        assertEquals(20.0, kept.startingHealth(20.0));
    }

    @Test
    void neverMoreThanTheNextBodysMaximum() {
        kept.keep(20.0);
        assertEquals(16.0, kept.startingHealth(16.0));
    }

    @Test
    void aHealthOfZeroOrLessCountsAsNothingKept() {
        kept.keep(0.0);
        assertEquals(20.0, kept.startingHealth(20.0));
        kept.keep(-3.0);
        assertEquals(20.0, kept.startingHealth(20.0));
    }

    @Test
    void theLastHealthKeptCounts() {
        kept.keep(10.0);
        kept.keep(14.5);
        assertEquals(14.5, kept.startingHealth(20.0));
    }

    @Test
    void peekingReadsTheHealthKeptWithoutUsingItUp() {
        kept.keep(10.8);
        assertEquals(java.util.OptionalDouble.of(10.8), kept.peek());
        assertEquals(java.util.OptionalDouble.of(10.8), kept.peek());
        assertEquals(10.8, kept.startingHealth(20.0));
    }

    @Test
    void peekingWithNothingKeptOrOnlyAHealthOfZeroGivesNothing() {
        assertEquals(java.util.OptionalDouble.empty(), kept.peek());
        kept.keep(0.0);
        assertEquals(java.util.OptionalDouble.empty(), kept.peek());
    }
}
