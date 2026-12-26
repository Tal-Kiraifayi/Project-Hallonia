package dev.hallonia.spike.paper;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class FirstAgeTest {
    @Test
    void aBodyTickedAtOnceIsNotFoundStill() {
        FirstAge age = new FirstAge();

        assertFalse(age.look(1));
        assertTrue(age.isAgeing());
        assertEquals("1", age.line());
    }

    @Test
    void aBodyNotTickedIsFoundStillOnceAndItsLineSaysWhenItWasTicked() {
        FirstAge age = new FirstAge();

        assertTrue(age.look(0));
        assertFalse(age.look(0));
        assertFalse(age.isAgeing());
        assertFalse(age.look(1));
        assertTrue(age.isAgeing());
        assertFalse(age.look(2));
        assertEquals("3", age.line());
    }

    @Test
    void aBodyThatStopsAgeingLaterIsNotAgeingAndItsLineStays() {
        FirstAge age = new FirstAge();
        age.look(1);

        assertFalse(age.look(1));
        assertFalse(age.isAgeing());
        assertEquals("1", age.line());
    }

    @Test
    void theLineSaysWhenThereWasNoBodyOrItWasNeverTicked() {
        FirstAge age = new FirstAge();
        assertEquals("none", age.line());

        age.look(0);
        age.look(0);
        assertEquals("never,looks:2", age.line());
    }
}
