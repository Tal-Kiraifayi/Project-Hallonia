package dev.hallonia.spike.core.loop;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Duration;
import org.junit.jupiter.api.Test;

/**
 * The rule of contract N16 alone (owner decision of 2027-01-01, "Yes, 300 calls (Recommended)"): so many calls are
 * served, every one after them is not, and what starts a new count. The silence is N3's, 120 seconds by default.
 */
class CallLimitTest {
    private static final long SECOND = Duration.ofSeconds(1).toNanos();
    private static final Duration SILENCE = Duration.ofSeconds(120);

    private final CallLimit limit = new CallLimit(3, SILENCE);

    private void serve(int calls, long now) {
        for (int call = 1; call <= calls; call++) {
            assertTrue(limit.serves(now), "call " + call);
        }
    }

    @Test
    void servesAsManyCallsAsTheLimitAndNoneAfterThem() {
        serve(3, 0);
        assertFalse(limit.serves(0), "the first past the limit");
        assertFalse(limit.serves(0), "the second past the limit");
    }

    @Test
    void theDefaultIsTheOwnersThreeHundred() {
        assertEquals(300, LoopSettings.DEFAULTS.callsPerLoop());
    }

    @Test
    void silenceAsLongAsTheLimitStartsANewCountAndNotOneNanosecondLess() {
        serve(3, 0);
        assertFalse(limit.serves(120 * SECOND - 1), "119.999999999 seconds after the last call");
        serve(3, 120 * SECOND - 1 + 120 * SECOND);
        assertFalse(limit.serves(240 * SECOND), "the new count ends too");
    }

    @Test
    void aCallThatIsNotServedBreaksTheSilenceToo() {
        serve(3, 0);
        for (int call = 1; call <= 10; call++) {
            assertFalse(limit.serves(call * 45 * SECOND), "a loop that does not listen, call " + call);
        }
    }

    @Test
    void anAttachStartsTheCountWithItsOwnCall() {
        serve(2, 0);
        limit.startsWithThisCall();
        serve(2, 0);
        assertFalse(limit.serves(0), "the attaching call is the first of the three");
    }

    @Test
    void aStopEndsTheCountAlsoPastTheLimit() {
        serve(3, 0);
        assertFalse(limit.serves(0));
        limit.ends();
        serve(3, 0);
        assertFalse(limit.serves(0));
    }

    /** The monotonic clock has no zero of its own: a negative reading is as good as any, as {@link System#nanoTime}'s. */
    @Test
    void theClockMayStartAnywhere() {
        serve(3, Long.MAX_VALUE - SECOND);
        assertFalse(limit.serves(Long.MAX_VALUE - SECOND + 2 * SECOND), "two seconds later, the reading wrapped round");
    }
}
