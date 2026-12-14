package dev.hallonia.spike.core;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

/** Expectations: Compass Javadoc (+X east, +Z south, eight words). */
class CompassTest {
    @Test
    void minusZIsNorth() {
        assertEquals("north", Compass.way(0, -10));
    }

    @Test
    void plusXIsEast() {
        assertEquals("east", Compass.way(10, 0));
    }

    @Test
    void plusZIsSouth() {
        assertEquals("south", Compass.way(0, 10));
    }

    @Test
    void minusXIsWest() {
        assertEquals("west", Compass.way(-10, 0));
    }

    @Test
    void theFourInBetween() {
        assertEquals("north-east", Compass.way(10, -10));
        assertEquals("south-east", Compass.way(10, 10));
        assertEquals("south-west", Compass.way(-10, 10));
        assertEquals("north-west", Compass.way(-10, -10));
    }

    @Test
    void eachWordCoversFortyFiveDegrees() {
        assertEquals("north", Compass.way(Math.tan(Math.toRadians(22)), -1));
        assertEquals("north-east", Compass.way(Math.tan(Math.toRadians(23)), -1));
        assertEquals("north", Compass.way(-Math.tan(Math.toRadians(22)), -1));
        assertEquals("north-west", Compass.way(-Math.tan(Math.toRadians(23)), -1));
    }

    @Test
    void hereIsSouth() {
        assertEquals("south", Compass.way(0, 0));
    }
}
