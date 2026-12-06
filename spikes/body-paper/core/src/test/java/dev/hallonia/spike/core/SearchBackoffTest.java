package dev.hallonia.spike.core;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

/** Expectations from Hallonia's own numbers: 40 ticks after a first search that finds nothing, doubling to at most 400. */
class SearchBackoffTest {
    @Test
    void theNumbers() {
        assertEquals(40, SearchBackoff.FIRST_WAIT_TICKS);
        assertEquals(400, SearchBackoff.LONGEST_WAIT_TICKS);
    }

    @Test
    void eachSearchInARowThatFindsNothingDoublesTheWaitUpToTheLongest() {
        SearchBackoff backoff = new SearchBackoff();
        List<Integer> waits = new ArrayList<>();
        for (int i = 0; i < 7; i++) {
            backoff.foundNothing();
            waits.add(backoff.waitTicks());
        }
        assertEquals(List.of(40, 80, 160, 320, 400, 400, 400), waits);
    }

    @Test
    void aWayFoundOrALeaderMovedStartsOver() {
        SearchBackoff backoff = new SearchBackoff();
        backoff.foundNothing();
        backoff.foundNothing();
        backoff.foundNothing();
        backoff.startOver();
        assertEquals(40, backoff.waitTicks());
        backoff.foundNothing();
        assertEquals(40, backoff.waitTicks());
        backoff.foundNothing();
        assertEquals(80, backoff.waitTicks());
    }

    @Test
    void beforeAnySearchTheWaitIsTheFirst() {
        assertEquals(40, new SearchBackoff().waitTicks());
    }
}
