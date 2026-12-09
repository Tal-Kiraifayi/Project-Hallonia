package dev.hallonia.spike.core;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.HashSet;
import java.util.List;
import org.junit.jupiter.api.Test;

/** Expectations from Hallonia's own numbers: 3 blocks across, 2 up or down, nearest first, the spot itself first of all. */
class NearbyCellsTest {
    private static final Cell SPOT = new Cell(10, 64, -5);

    @Test
    void theNumbers() {
        assertEquals(3, NearbyCells.ACROSS);
        assertEquals(2, NearbyCells.UP_OR_DOWN);
    }

    @Test
    void theSpotItselfComesFirstThenTheSameLevelAboveTheLevelBelow() {
        List<Cell> cells = NearbyCells.around(SPOT);
        assertEquals(SPOT, cells.get(0));
        assertEquals(SPOT.above(), cells.get(1));
        assertEquals(SPOT.below(), cells.get(2));
    }

    @Test
    void nearerAcrossAlwaysComesFirst() {
        List<Cell> cells = NearbyCells.around(SPOT);
        int last = 0;
        for (Cell cell : cells) {
            int across = (cell.x() - SPOT.x()) * (cell.x() - SPOT.x()) + (cell.z() - SPOT.z()) * (cell.z() - SPOT.z());
            assertTrue(across >= last, cell.toString());
            last = across;
        }
    }

    @Test
    void everyCellIsWithinReachAndNoneTwice() {
        List<Cell> cells = NearbyCells.around(SPOT);
        assertEquals(cells.size(), new HashSet<>(cells).size());
        assertTrue(cells.stream().allMatch(cell -> Math.abs(cell.y() - SPOT.y()) <= 2
                && Math.hypot(cell.x() - SPOT.x(), cell.z() - SPOT.z()) <= 3.0));
        assertEquals(29 * 5, cells.size());
    }

    /**
     * A reach of its own, for the one use that asks it: the nearest standing place within 16 blocks of an owner who
     * joins (the Epic 0 design, decision 38). 16 across, measured as the work area's search measures its 16 blocks
     * (block columns whose offset is within 16 straight across), and today's 2 up or down: 797 columns of 5 cells.
     */
    @Test
    void aReachOfItsOwnCountsAcrossAsTheWorkAreaDoes() {
        List<Cell> cells = NearbyCells.around(SPOT, 16, 2);
        assertEquals(SPOT, cells.get(0));
        assertEquals(797 * 5, cells.size());
        assertEquals(cells.size(), new HashSet<>(cells).size());
        assertTrue(cells.contains(SPOT.offset(16, 0, 0)));
        assertTrue(cells.contains(SPOT.offset(0, -2, -16)));
        assertTrue(cells.contains(SPOT.offset(11, 0, 11)));
        assertFalse(cells.contains(SPOT.offset(16, 0, 1)));
        assertFalse(cells.contains(SPOT.offset(12, 0, 12)));
        assertFalse(cells.contains(SPOT.offset(0, 3, 0)));
    }

    @Test
    void aReachOfItsOwnKeepsTheOrderNearestFirst() {
        List<Cell> cells = NearbyCells.around(SPOT, 16, 2);
        int last = 0;
        for (Cell cell : cells) {
            int across = (cell.x() - SPOT.x()) * (cell.x() - SPOT.x()) + (cell.z() - SPOT.z()) * (cell.z() - SPOT.z());
            assertTrue(across >= last, cell.toString());
            last = across;
        }
        assertEquals(List.of(SPOT, SPOT.above(), SPOT.below()), cells.subList(0, 3));
    }

    /** The sorted offsets of a reach are worked out once, not on every try: the same list each time. */
    @Test
    void theOffsetsOfAReachAreWorkedOutOnce() {
        assertSame(NearbyCells.offsets(16, 2), NearbyCells.offsets(16, 2));
        assertSame(NearbyCells.offsets(3, 2), NearbyCells.offsets(3, 2));
    }

    @Test
    void theSameSpotGivesTheSameOrder() {
        assertEquals(NearbyCells.around(SPOT), NearbyCells.around(SPOT));
    }
}
