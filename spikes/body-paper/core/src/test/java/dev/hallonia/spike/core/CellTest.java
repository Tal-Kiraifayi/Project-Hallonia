package dev.hallonia.spike.core;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

/** Expectations: plain geometry. A distance between two cells is never negative and never not a number, however far apart. */
class CellTest {
    @Test
    void aNearDistanceCountsEveryAxis() {
        assertEquals(3.0, new Cell(0, 0, 0).distanceTo(new Cell(1, 2, 2)));
        assertEquals(9.0, new Cell(0, 0, 0).squaredDistanceTo(new Cell(1, 2, 2)));
    }

    @Test
    void aFarDistanceDoesNotOverflow() {
        assertEquals(50_000.0, new Cell(0, 1, 0).distanceTo(new Cell(50_000, 1, 0)));
        assertEquals(2.5E9, new Cell(0, 1, 0).squaredDistanceTo(new Cell(50_000, 1, 0)));
    }

    @Test
    void cellsAtOppositeEndsOfTheWholeNumbersAreFarApart() {
        Cell least = new Cell(Integer.MIN_VALUE, 0, 0);
        Cell most = new Cell(Integer.MAX_VALUE, 0, 0);
        assertEquals(Math.pow(2, 32) - 1, least.distanceTo(most));
    }
}
