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

    /**
     * LogText.java:15: "Control characters become spaces, and the text is cut to {@code longest} characters." The
     * controls count as characters, are replaced and not stripped, and a space at the end of the cut is kept.
     */
    @Test
    void controlsBecomeSpacesBeforeTheCutAndATrailingSpaceIsKept() {
        assertEquals("A B ", LogText.safe("A\rB\tC", 4));
    }
}
