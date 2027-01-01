package dev.hallonia.spike.core;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

/** Expectations: Compass Javadoc (+X east, +Z south); distance is straight across, rounded to a whole block. */
class BearingTest {
    @Test
    void twentyBlocksEast() {
        assertEquals(new Bearing(20, "east"), Bearing.of(0, 0, 20, 0));
    }

    @Test
    void wayIsFromTheOwnerToThePlace() {
        assertEquals(new Bearing(5, "north"), Bearing.of(10, 10, 10, 5));
    }

    @Test
    void distanceRoundsToTheNearestBlock() {
        assertEquals(3, Bearing.of(0, 0, 3.4, 0).blocks());
        assertEquals(4, Bearing.of(0, 0, 3.5, 0).blocks());
    }
}
