package dev.hallonia.spike.core;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

/** The one cleaning of text from outside before it reaches the server's log: control characters become spaces, cut. */
class LogTextTest {
    @Test
    void controlCharactersBecomeSpaces() {
        assertEquals("a b c", LogText.safe("a\nb\tc", 64));
    }

    @Test
    void longTextIsCutAtTheLimit() {
        assertEquals("abc", LogText.safe("abcdef", 3));
    }
}
