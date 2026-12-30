package dev.hallonia.spike.core;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.hallonia.spike.core.AskedOnce.Answer;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;

/** Issue 511, pickup: a job asks once for each item entity and remembers a real answer, a refusal above all. */
class AskedOnceTest {
    private final AskedOnce asked = new AskedOnce();
    private final UUID item = UUID.randomUUID();
    private int questions;

    private Answer ask(Answer answer) {
        questions++;
        return answer;
    }

    /** A pickup looks every tick: a refused item must not be asked about on the next one. */
    @Test
    void aRefusalIsRememberedAndNotAskedAgain() {
        assertEquals(Answer.NO, asked.ask(item, () -> ask(Answer.NO)));
        assertEquals(Answer.NO, asked.ask(item, () -> ask(Answer.YES)));
        assertEquals(1, questions);
        assertTrue(asked.isRefused(item));
        assertEquals(Set.of(item), asked.refused());
    }

    /** Asked once is asked once, also for a yes. */
    @Test
    void aYesIsRememberedToo() {
        assertEquals(Answer.YES, asked.ask(item, () -> ask(Answer.YES)));
        assertEquals(Answer.YES, asked.ask(item, () -> ask(Answer.NO)));
        assertEquals(1, questions);
        assertFalse(asked.isRefused(item));
    }

    /** Each item entity is its own question. */
    @Test
    void anotherItemIsAskedAbout() {
        asked.ask(item, () -> ask(Answer.NO));
        assertEquals(Answer.YES, asked.ask(UUID.randomUUID(), () -> ask(Answer.YES)));
        assertEquals(2, questions);
    }

    /** An owner who could not be asked has said nothing: not a refusal once they are back, so it is asked again. */
    @Test
    void noAnswerIsNotRememberedAsARefusal() {
        assertEquals(Answer.NO_ANSWER, asked.ask(item, () -> ask(Answer.NO_ANSWER)));
        assertFalse(asked.isRefused(item));
        assertTrue(asked.refused().isEmpty());
        assertEquals(Answer.YES, asked.ask(item, () -> ask(Answer.YES)));
        assertEquals(2, questions);
    }

    /** A question that fails has no answer: nothing is remembered, and a later tick asks again. */
    @Test
    void aQuestionThatThrowsIsNotRemembered() {
        assertThrows(IllegalStateException.class, () -> asked.ask(item, () -> {
            throw new IllegalStateException("listener");
        }));
        assertFalse(asked.isRefused(item));
        assertEquals(Answer.YES, asked.ask(item, () -> ask(Answer.YES)));
    }

    /** A yes holds for the stack it was given for: the pickup forgets it when the stack is another, and asks again. */
    @Test
    void aForgottenYesIsAskedAgain() {
        asked.ask(item, () -> ask(Answer.YES));
        asked.forget(item);
        assertEquals(Answer.NO, asked.ask(item, () -> ask(Answer.NO)));
        assertEquals(2, questions);
        assertTrue(asked.isRefused(item));
    }

    /** An item nobody asked about is not refused. */
    @Test
    void anItemNotAskedAboutIsNotRefused() {
        assertFalse(asked.isRefused(item));
        assertTrue(asked.refused().isEmpty());
    }
}
