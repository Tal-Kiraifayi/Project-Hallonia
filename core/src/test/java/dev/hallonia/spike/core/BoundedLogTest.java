package dev.hallonia.spike.core;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

/** Expectations: a log with a bound says a cause once, at most its limit of lines, and then one line about the rest. */
class BoundedLogTest {
    private final List<String> said = new ArrayList<>();

    @Test
    void aCauseIsSaidOnceUntilItIsCleared() {
        BoundedLog log = new BoundedLog(said::add, 10);
        assertTrue(log.once("a", "first"));
        assertFalse(log.once("a", "again"));
        log.cleared("a");
        assertTrue(log.once("a", "later"));
        assertEquals(List.of("first", "later"), said);
    }

    @Test
    void atTheLimitOneLastLineSaysMoreAreLeftOutAndThenItIsQuiet() {
        BoundedLog log = new BoundedLog(said::add, 2);
        log.once("a", "one");
        log.once("b", "two");
        assertFalse(log.once("c", "three"));
        assertFalse(log.once("d", "four"));
        assertEquals(List.of("one", "two", "more lines of this log are left out"), said);
        assertEquals(3, log.lines());
    }

    @Test
    void aSinkThatThrowsChangesNothing() {
        BoundedLog log = new BoundedLog(line -> {
            throw new IllegalStateException("no");
        }, 5);
        assertTrue(log.once("a", "one"));
        assertEquals(1, log.lines());
    }
}
