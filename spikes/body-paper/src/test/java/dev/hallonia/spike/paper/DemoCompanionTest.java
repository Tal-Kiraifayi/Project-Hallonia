package dev.hallonia.spike.paper;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

/** The owner's part {@code tooFarAway} as the companion fills it, written out in full. */
class DemoCompanionTest {
    /** It names the companion by the name it is given, whatever it is. */
    @Test
    void theTooFarAwayLineCarriesTheNameGiven() {
        assertEquals("Wren is too far away", DemoCompanion.tooFarAwayLine("Wren"));
    }
}
