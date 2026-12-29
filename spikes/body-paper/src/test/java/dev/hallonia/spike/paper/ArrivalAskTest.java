package dev.hallonia.spike.paper;

import static org.junit.jupiter.api.Assertions.assertEquals;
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
        assertFalse(ask.allows(() -> {
            asked.incrementAndGet();
            return false;
        }));
        assertFalse(ask.allows(() -> {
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
        assertFalse(ask.allows(() -> false));
    }

    /** A yes is not asked again during the stay. */
    @Test
    void aYesIsKeptForTheStay() {
        ArrivalAsk ask = new ArrivalAsk();
        assertTrue(ask.allows(() -> true));
        assertTrue(ask.allows(() -> {
            throw new AssertionError("asked again during the stay");
        }));
    }

    /** "The yes never expires" (the reader's point 2): after the stay, a neighbour's claim is heard. */
    @Test
    void aYesExpiresWhenTheStayIsOver() {
        ArrivalAsk ask = new ArrivalAsk();
        assertTrue(ask.allows(() -> true));
        ask.forget();
        assertFalse(ask.allows(() -> false));
    }
}
