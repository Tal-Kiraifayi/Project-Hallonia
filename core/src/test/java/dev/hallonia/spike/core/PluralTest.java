package dev.hallonia.spike.core;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

/** Expectations: Plural Javadoc ("1 log", "4 logs"). */
class PluralTest {
    @Test
    void oneIsSingular() {
        assertEquals("1 log", Plural.of(1, "log"));
    }

    @Test
    void fourIsPlural() {
        assertEquals("4 logs", Plural.of(4, "log"));
    }

    @Test
    void zeroIsPlural() {
        assertEquals("0 logs", Plural.of(0, "log"));
    }
}
