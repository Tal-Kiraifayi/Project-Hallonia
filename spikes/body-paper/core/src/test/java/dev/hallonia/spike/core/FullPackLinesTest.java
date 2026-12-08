package dev.hallonia.spike.core;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

/**
 * Expectations: the owner's two lines as typed on 2026-12-07, punctuation included, a straight apostrophe in
 * "Aren't" (the Epic 0 design's decision 34; the loop contract's W4, section 11).
 */
class FullPackLinesTest {
    @Test
    void longLineAsTyped() {
        assertEquals("My inventory is full. I cannot carry anymore. Take some things from me if I need to carry something else.",
                FullPackLines.LONG.words());
    }

    @Test
    void shortLineAsTyped() {
        assertEquals("Aren't you gonna get that?", FullPackLines.SHORT.words());
    }
}
