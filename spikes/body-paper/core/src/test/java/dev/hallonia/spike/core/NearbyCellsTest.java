package dev.hallonia.spike.core;

import static org.junit.jupiter.api.Assertions.assertEquals;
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

    @Test
    void theSameSpotGivesTheSameOrder() {
        assertEquals(NearbyCells.around(SPOT), NearbyCells.around(SPOT));
    }
}
