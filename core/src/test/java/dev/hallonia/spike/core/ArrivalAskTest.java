package dev.hallonia.spike.core;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static dev.hallonia.spike.core.ArrivalAsk.Answer.CANCELLED;
import static dev.hallonia.spike.core.ArrivalAsk.Answer.NO;
import static dev.hallonia.spike.core.ArrivalAsk.Answer.YES;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;

/** How long a yes from the owner's protection plugins lasts: one stay at the place. */
class ArrivalAskTest {
    /** ArrivalAsk, "a no is never kept": a refusal asked again is asked again, and may not turn into a yes by itself. */
    @Test
    void aNoIsAskedAgainAndStaysANo() {
        ArrivalAsk ask = new ArrivalAsk();
        AtomicInteger asked = new AtomicInteger();
        assertEquals(NO, ask.allows(() -> {
            asked.incrementAndGet();
            return false;
        }));
        assertEquals(NO, ask.allows(() -> {
            asked.incrementAndGet();
            return false;
        }));
        assertEquals(2, asked.get());
    }

    /** "The yes is held only after the answer": an ask that throws leaves no yes behind. */
    @Test
    void anAskThatThrowsHoldsNoYes() {
        ArrivalAsk ask = new ArrivalAsk();
        assertThrows(IllegalStateException.class, () -> ask.allows(() -> {
            throw new IllegalStateException("staged");
        }));
        assertEquals(NO, ask.allows(() -> false));
    }

    /** A yes is not asked again during the stay. */
    @Test
    void aYesIsKeptForTheStay() {
        ArrivalAsk ask = new ArrivalAsk();
        assertEquals(YES, ask.allows(() -> true));
        assertEquals(YES, ask.allows(() -> {
            throw new AssertionError("asked again during the stay");
        }));
    }

    /** What a caller looks at to know whether {@link ArrivalAsk#allows} would raise a question now. */
    @Test
    void aYesIsHeldFromTheAnswerToTheEndOfTheStay() {
        ArrivalAsk ask = new ArrivalAsk();
        assertFalse(ask.holdsAYes(), "before the first question");
        ask.allows(() -> false);
        assertFalse(ask.holdsAYes(), "after a no");
        ask.allows(() -> true);
        assertTrue(ask.holdsAYes(), "after a yes");
        ask.forget();
        assertFalse(ask.holdsAYes(), "after the stay");
    }

    /** "The yes never expires" (the reader's point 2): after the stay, a neighbour's claim is heard. */
    @Test
    void aYesExpiresWhenTheStayIsOver() {
        ArrivalAsk ask = new ArrivalAsk();
        assertEquals(YES, ask.allows(() -> true));
        ask.forget();
        assertEquals(NO, ask.allows(() -> false));
    }

    /** A listener that sets the errand aside inside the question: the returning yes is not kept, and it asks again. */
    @Test
    void aPauseDuringTheAskCancelsItAndItsYesIsNotKept() {
        ArrivalAsk ask = new ArrivalAsk();
        assertEquals(CANCELLED, ask.allows(() -> {
            ask.forget();
            return true;
        }));
        AtomicInteger asked = new AtomicInteger();
        assertEquals(NO, ask.allows(() -> {
            asked.incrementAndGet();
            return false;
        }));
        assertEquals(1, asked.get());
    }

    /** The same for a no that returns after a pause: it is no refusal of the stay that has begun since. */
    @Test
    void aNoThatReturnsAfterAPauseIsCancelledToo() {
        ArrivalAsk ask = new ArrivalAsk();
        assertEquals(CANCELLED, ask.allows(() -> {
            ask.forget();
            return false;
        }));
    }
}
