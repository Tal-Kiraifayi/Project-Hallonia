package dev.hallonia.spike.core;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

/** Expectations: TickParts Javadoc, and the demo_tick_part_that_throws checks in TickPartsChecks. */
class TickPartsTest {
    private final TickParts parts = new TickParts();

    @Test
    void aPartThatThrowsDoesNotStopTheNextPart() {
        List<String> ran = new ArrayList<>();
        parts.run(() -> {
            throw new IllegalStateException("broken");
        });
        parts.run(() -> ran.add("second"));
        assertEquals(List.of("second"), ran);
    }

    @Test
    void anAskingPartThatThrowsGivesTheAnswerForThat() {
        String answer = parts.ask(() -> {
            throw new IllegalStateException("broken");
        }, "fallback");
        assertEquals("fallback", answer);
    }

    @Test
    void anAskingPartThatDoesNotThrowGivesItsOwnAnswer() {
        assertEquals("own", parts.ask(() -> "own", "fallback"));
    }

    @Test
    void aPartThatThrowsDoesNotStopTheNextAskingPart() {
        parts.run(() -> {
            throw new IllegalStateException("broken");
        });
        assertEquals("own", parts.ask(() -> "own", "fallback"));
    }

    @Test
    void finishThrowsWhatTheFirstThrowAndNotALaterOne() {
        IllegalStateException one = new IllegalStateException("one");
        parts.run(() -> {
            throw one;
        });
        parts.run(() -> {
            throw new IllegalArgumentException("two");
        });
        assertSame(one, assertThrows(IllegalStateException.class, parts::finish));
    }

    @Test
    void finishAddsTheLaterThrowsAsSuppressed() {
        IllegalStateException one = new IllegalStateException("one");
        IllegalArgumentException two = new IllegalArgumentException("two");
        UnsupportedOperationException three = new UnsupportedOperationException("three");
        parts.run(() -> {
            throw one;
        });
        parts.run(() -> {
            throw two;
        });
        parts.ask(() -> {
            throw three;
        }, 0);
        Throwable thrown = assertThrows(IllegalStateException.class, parts::finish);
        assertArrayEquals(new Throwable[] {two, three}, thrown.getSuppressed());
    }

    @Test
    void theSameThrowTwiceIsNotSuppressedIntoItself() {
        IllegalStateException one = new IllegalStateException("one");
        parts.run(() -> {
            throw one;
        });
        parts.run(() -> {
            throw one;
        });
        assertSame(one, assertThrows(IllegalStateException.class, parts::finish));
        assertEquals(0, one.getSuppressed().length);
    }

    @Test
    void aThrowFromOutsideThePartsCarriesWhatAPartThrewBefore() {
        IllegalStateException one = new IllegalStateException("one");
        IllegalStateException outside = new IllegalStateException("outside");
        parts.run(() -> {
            throw one;
        });
        parts.suppressInto(outside);
        assertArrayEquals(new Throwable[] {one}, outside.getSuppressed());
    }

    @Test
    void aThrowFromOutsideThePartsCarriesNothingWhenNoPartThrewOrItIsTheSame() {
        IllegalStateException outside = new IllegalStateException("outside");
        parts.suppressInto(outside);
        assertEquals(0, outside.getSuppressed().length);
        parts.run(() -> {
            throw outside;
        });
        parts.suppressInto(outside);
        assertEquals(0, outside.getSuppressed().length);
    }

    @Test
    void finishReturnsWhenNothingThrew() {
        parts.run(() -> { });
        parts.ask(() -> "own", "fallback");
        assertDoesNotThrow(parts::finish);
    }

    @Test
    void anErrorIsNotCaught() {
        assertThrows(StackOverflowError.class, () -> parts.run(() -> {
            throw new StackOverflowError();
        }));
        assertThrows(StackOverflowError.class, () -> parts.ask(() -> {
            throw new StackOverflowError();
        }, 0));
    }

    @Test
    void aPartThatDoesNotThrowRunsOnce() {
        int[] ran = new int[1];
        parts.run(() -> ran[0]++);
        assertEquals(1, ran[0]);
    }
}
