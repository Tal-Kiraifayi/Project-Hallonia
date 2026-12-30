package dev.hallonia.spike.paper;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;

/**
 * When a check judges the "AI has gone" line too late: late by the clock, 65 seconds when due at 60, and more than 41
 * server ticks past the due tick. Either alone is only a slow machine.
 */
class AiGoneChecksTest {
    private static final long FIVE_SECONDS = TimeUnit.SECONDS.toNanos(5);
    private static final long LONG_LATE = TimeUnit.SECONDS.toNanos(30);

    @Test
    void fortyOneTicksPastTheDueTickAreNotTooLateHoweverLateTheClock() {
        assertFalse(AiGoneChecks.isTooLate(LONG_LATE, 41));
    }

    @Test
    void fortyTwoTicksPastTheDueTickAreTooLateWhenTheClockIsLateToo() {
        assertTrue(AiGoneChecks.isTooLate(LONG_LATE, 42));
    }

    @Test
    void theClockAtExactlyFiveSecondsPastDueIsNotLateHoweverManyTicks() {
        assertFalse(AiGoneChecks.isTooLate(FIVE_SECONDS, 1000));
    }

    @Test
    void theClockOneNanosecondPastFiveSecondsIsLateWhenTheTicksAreToo() {
        assertTrue(AiGoneChecks.isTooLate(FIVE_SECONDS + 1, 42));
        assertFalse(AiGoneChecks.isTooLate(FIVE_SECONDS + 1, 41));
    }

    @Test
    void aLineBeforeItWasDueIsNeverTooLate() {
        assertFalse(AiGoneChecks.isTooLate(-1, -1));
    }
}
