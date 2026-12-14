package dev.hallonia.spike.core.loop;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

/** The edges of the name rule (Epic 0 design, S0.2.1, settings table): lengths 0, 1, 16 and 17; codes 32, 33, 126 and 127; a non-ASCII letter; case. */
class PlayerNamesTest {
    @Test
    void lengthsOneAndSixteenAreValidZeroAndSeventeenAreNot() {
        assertFalse(PlayerNames.isValid(""));
        assertTrue(PlayerNames.isValid("a"));
        assertTrue(PlayerNames.isValid("a".repeat(16)));
        assertFalse(PlayerNames.isValid("a".repeat(17)));
    }

    @Test
    void codesThirtyThreeToOneHundredTwentySixAreValidAndTheirNeighboursAreNot() {
        assertFalse(PlayerNames.isValid("a" + (char) 32));
        assertTrue(PlayerNames.isValid("a" + (char) 33));
        assertTrue(PlayerNames.isValid("a" + (char) 126));
        assertFalse(PlayerNames.isValid("a" + (char) 127));
    }

    @Test
    void aLetterOutsideAsciiIsNotValid() {
        assertFalse(PlayerNames.isValid("émile"));
    }

    @Test
    void namesMatchWithoutRegardToCase() {
        assertTrue(PlayerNames.same("Alex", "aLEX"));
        assertFalse(PlayerNames.same("Alex", "Alex2"));
    }
}
