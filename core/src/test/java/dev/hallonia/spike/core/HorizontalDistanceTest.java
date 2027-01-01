package dev.hallonia.spike.core;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

/** Straight across, on the x and z of each place, height not asked: a 3, 4, 5 triangle is 5 blocks. */
class HorizontalDistanceTest {
    @Test
    void straightAcross() {
        assertEquals(5.0, HorizontalDistance.between(1.0, 2.0, 4.0, 6.0));
        assertEquals(5.0, HorizontalDistance.between(4.0, 6.0, 1.0, 2.0));
    }

    @Test
    void thePlaceItselfIsNoDistance() {
        assertEquals(0.0, HorizontalDistance.between(-7.5, 3.25, -7.5, 3.25));
    }
}
