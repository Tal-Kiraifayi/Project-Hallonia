package dev.hallonia.spike.core;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;

/** Which companions wait for a second login's owner: told by the session's listener, read by the AI loop's thread. */
class WaitingCompanionsTest {
    private final WaitingCompanions waiting = new WaitingCompanions();

    @Test
    void nobodyWaitsToBeginWith() {
        assertFalse(waiting.isWaiting("a"));
    }

    @Test
    void aCompanionToldToWaitWaitsAndOthersDoNot() {
        waiting.waits("a");
        assertTrue(waiting.isWaiting("a"));
        assertFalse(waiting.isWaiting("b"));
    }

    @Test
    void aCompanionToldItIsBackWaitsNoMore() {
        waiting.waits("a");
        waiting.waits("b");
        waiting.isBack("a");
        assertEquals(List.of(false, true), List.of(waiting.isWaiting("a"), waiting.isWaiting("b")));
    }

    /** The end of a companion clears its wait: nothing of it is left to mark a later companion of that owner. */
    @Test
    void theEndOfACompanionClearsItsWait() {
        waiting.waits("a");
        waiting.ended("a");
        assertFalse(waiting.isWaiting("a"));
    }

    /** WaitingCompanions.java:7: the companions are held "by key"; :9: "A companion's end clears its wait." */
    @Test
    void theEndOfOneCompanionLeavesTheWaitOfAnotherKey() {
        waiting.waits("a");
        waiting.waits("b");
        waiting.ended("a");
        assertFalse(waiting.isWaiting("a"));
        assertTrue(waiting.isWaiting("b"));
    }

    @Test
    void toldTwiceToWaitIsOneWaitAndOneReturnEndsIt() {
        waiting.waits("a");
        waiting.waits("a");
        waiting.isBack("a");
        assertFalse(waiting.isWaiting("a"));
    }

    @Test
    void itCanBeReadFromOtherThreadsWhileItIsWritten() {
        IntStream.range(0, 2000).parallel().forEach(number -> {
            String key = "k" + number % 50;
            waiting.waits(key);
            waiting.isWaiting(key);
            waiting.isBack(key);
        });
        assertFalse(waiting.isWaiting("k1"));
    }
}
