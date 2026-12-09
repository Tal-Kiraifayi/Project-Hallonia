package dev.hallonia.spike.paper;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

/** The owner's part {@code tooFarAway} as their body's owner fills it, written out in full. */
class BodyPresenceTest {
    /** It names the companion by the name it is given, whatever it is. */
    @Test
    void theTooFarAwayLineCarriesTheNameGiven() {
        assertEquals("Wren is too far away", BodyPresence.tooFarAwayLine("Wren"));
    }
}
