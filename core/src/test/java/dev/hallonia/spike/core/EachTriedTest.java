package dev.hallonia.spike.core;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

class EachTriedTest {
    private final List<String> done = new ArrayList<>();
    private final Error error = new AssertionError("staged");
    private final RuntimeException trouble = new IllegalStateException("staged");

    private void failsWithAnError() {
        done.add("error");
        throw error;
    }

    private void failsWithTrouble() {
        done.add("trouble");
        throw trouble;
    }

    /** Fails if an Error keeps a later step from being done, or if a later throw takes its place. */
    @Test
    void eachStepIsDoneAndTheFirstThrowGoesOnWithTheLaterOnesAddedToIt() {
        assertSame(error, assertThrows(AssertionError.class, () -> EachTried.all(List.of(this::failsWithAnError,
                this::failsWithTrouble, () -> done.add("last")))));
        assertEquals(List.of("error", "trouble", "last"), done);
        assertArrayEquals(new Throwable[] {trouble}, error.getSuppressed());
    }

    @Test
    void aFirstThrowThatIsNoErrorGoesOnAsItIs() {
        assertSame(trouble, assertThrows(IllegalStateException.class, () -> EachTried.all(List.of(
                this::failsWithTrouble, this::failsWithAnError))));
        assertArrayEquals(new Throwable[] {error}, trouble.getSuppressed());
    }

    /** A throwable cannot be suppressed by itself: adding it would throw something else. */
    @Test
    void theSameThrowTwiceIsNotAddedToItself() {
        assertSame(trouble, assertThrows(IllegalStateException.class, () -> EachTried.all(List.of(
                this::failsWithTrouble, this::failsWithTrouble))));
        assertEquals(0, trouble.getSuppressed().length);
    }

    @Test
    void withNoThrowNothingIsThrown() {
        assertDoesNotThrow(() -> EachTried.all(List.of(() -> done.add("one"), () -> done.add("two"))));
        assertEquals(List.of("one", "two"), done);
    }
}
