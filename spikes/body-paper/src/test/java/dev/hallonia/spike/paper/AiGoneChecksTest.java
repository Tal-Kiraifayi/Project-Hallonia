package dev.hallonia.spike.paper;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;

/**
 * When a check judges the "AI has gone" line too late: late by the clock, 65 seconds when due at 60, and more than 41
 * server ticks past the due tick. Either alone is only a slow machine. And when a wait for something the server's ticks
 * bring is over: one of 15 seconds lasts 15 by the clock and 300 ticks, 20 a second.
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

    @Test
    void aWaitIsNotOverWhileTheServerHasTickedTooFewTimesHoweverLateTheClock() {
        assertFalse(AiGoneChecks.isWaitOver(15, LONG_LATE, 15));
        assertFalse(AiGoneChecks.isWaitOver(15, LONG_LATE, 300));
    }

    @Test
    void aWaitIsNotOverBeforeItsSecondsHoweverManyTicks() {
        assertFalse(AiGoneChecks.isWaitOver(15, TimeUnit.SECONDS.toNanos(15), 1000));
    }

    @Test
    void aWaitIsOverOnceTheClockAndTheTicksHaveBothRunOut() {
        assertTrue(AiGoneChecks.isWaitOver(15, TimeUnit.SECONDS.toNanos(15) + 1, 301));
    }
}
