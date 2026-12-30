package dev.hallonia.spike.core;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;

/** Issue 511, pickup: a job asks once for each item entity and remembers the answer, a refusal above all. */
class AskedOnceTest {
    private final AskedOnce asked = new AskedOnce();
    private final UUID item = UUID.randomUUID();
    private int questions;

    private boolean ask(boolean answer) {
        questions++;
        return answer;
    }

    /** A pickup looks every tick: a refused item must not be asked about on the next one. */
    @Test
    void aRefusalIsRememberedAndNotAskedAgain() {
        assertFalse(asked.allowed(item, () -> ask(false)));
        assertFalse(asked.allowed(item, () -> ask(true)));
        assertEquals(1, questions);
        assertTrue(asked.isRefused(item));
        assertEquals(Set.of(item), asked.refused());
    }

    /** Asked once is asked once, also for a yes. */
    @Test
    void aYesIsRememberedToo() {
        assertTrue(asked.allowed(item, () -> ask(true)));
        assertTrue(asked.allowed(item, () -> ask(false)));
        assertEquals(1, questions);
        assertFalse(asked.isRefused(item));
    }

    /** Each item entity is its own question. */
    @Test
    void anotherItemIsAskedAbout() {
        asked.allowed(item, () -> ask(false));
        assertTrue(asked.allowed(UUID.randomUUID(), () -> ask(true)));
        assertEquals(2, questions);
    }

    /** A question that fails has no answer: nothing is remembered, and a later tick asks again. */
    @Test
    void aQuestionThatThrowsIsNotRemembered() {
        assertThrows(IllegalStateException.class, () -> asked.allowed(item, () -> {
            throw new IllegalStateException("listener");
        }));
        assertFalse(asked.isRefused(item));
        assertTrue(asked.allowed(item, () -> ask(true)));
    }

    /** An item nobody asked about is not refused. */
    @Test
    void anItemNotAskedAboutIsNotRefused() {
        assertFalse(asked.isRefused(item));
        assertTrue(asked.refused().isEmpty());
    }
}
