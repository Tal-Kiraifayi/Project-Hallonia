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

    /**
     * Cell.java:17 and :22: "The cell's middle, across" and "along" are the whole-block coordinate plus a half, so a
     * cell at x -3, z 4 has its middle at x -2.5, z 4.5 (a negative cell's middle is above its number, not below). Its
     * height, 17, is in neither. Catches swapped axes, a middle taken from the height, and a wrong sign for a negative
     * cell.
     */
    @Test
    void theMiddleOfACellIsAHalfBlockOnFromItsNumbersAcrossAndAlong() {
        Cell cell = new Cell(-3, 17, 4);
        assertEquals(-2.5, cell.middleX());
        assertEquals(4.5, cell.middleZ());
    }

    @Test
    void cellsAtOppositeEndsOfTheWholeNumbersAreFarApart() {
        Cell least = new Cell(Integer.MIN_VALUE, 0, 0);
        Cell most = new Cell(Integer.MAX_VALUE, 0, 0);
        assertEquals(Math.pow(2, 32) - 1, least.distanceTo(most));
    }
}
