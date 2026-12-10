package dev.hallonia.spike.core;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;

/**
 * Expectations from Hallonia's own numbers: 3 blocks across, 2 up or down, nearest first, the spot itself first of all;
 * and for a companion's joining, from the Epic 0 design's decision 38: within 16 blocks of where their owner stands,
 * measured straight across to the middle of a block, nearest first.
 */
class NearbyCellsTest {
    private static final Cell SPOT = new Cell(10, 64, -5);
    /** Where an owner stands in the block {@link #SPOT}, far off its middle: at .99 and .99 of it. */
    private static final double OFF_MIDDLE_X = 10.99;
    private static final double OFF_MIDDLE_Z = -4.01;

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

    /** 16 columns over and 1 across: 15.51 and 0.51 from the owner, so 15.52 blocks off. One 16 back is 16.49 off. */
    @Test
    void aColumnWithinReachOfWhereOneStandsIsThereThoughItsOffsetIsOverIt() {
        List<Cell> cells = NearbyCells.withinReachOf(OFF_MIDDLE_X, 64, OFF_MIDDLE_Z, 16, 2);
        assertTrue(cells.contains(SPOT.offset(16, 0, 1)), "16 over and 1 across, 15.52 blocks off, is missing");
        assertFalse(cells.contains(SPOT.offset(-16, 0, 0)), "16 back, 16.49 blocks off, is there");
    }

    /** 9 over and 9 across is 8.51 each way, 12.03 blocks off; 9 over and 9 across the other way 9.49, 13.42 off. */
    @Test
    void ofTwoColumnsTheOneNearerToWhereOneStandsComesFirst() {
        List<Cell> cells = NearbyCells.withinReachOf(OFF_MIDDLE_X, 64, OFF_MIDDLE_Z, 16, 2);
        int nearer = cells.indexOf(SPOT.offset(9, 0, 9));
        int farther = cells.indexOf(SPOT.offset(-9, 0, -9));
        assertTrue(nearer >= 0 && nearer < farther,
                "the one 12.03 blocks off is at " + nearer + ", the one 13.42 off at " + farther);
    }

    /**
     * Wherever in their block one stands, every cell whose block's middle is within 16 of them and no other, none
     * twice: against a plain count over more columns than can be within 16.
     */
    @Test
    void everyCellWithinReachOfWhereOneStandsAndNoOther() {
        double[] placesInABlock = {0.0, 0.01, 0.25, 0.5, 0.7, 0.99};
        for (double inX : placesInABlock) {
            for (double inZ : placesInABlock) {
                double x = SPOT.x() + inX;
                double z = SPOT.z() + inZ;
                List<Cell> cells = NearbyCells.withinReachOf(x, 64, z, 16, 2);
                Set<Cell> counted = cellsCountedOneByOne(x, z);
                Set<Cell> missing = new HashSet<>(counted);
                cells.forEach(missing::remove);
                Set<Cell> beyond = new HashSet<>(cells);
                beyond.removeAll(counted);
                assertEquals("0 missing, 0 beyond, of " + counted.size(), missing.size() + " missing, " + beyond.size()
                        + " beyond, of " + cells.size(), "at " + inX + ", " + inZ + " of the block");
            }
        }
    }

    private static Set<Cell> cellsCountedOneByOne(double x, double z) {
        Set<Cell> within = new HashSet<>();
        for (int cellX = SPOT.x() - 20; cellX <= SPOT.x() + 20; cellX++) {
            for (int cellZ = SPOT.z() - 20; cellZ <= SPOT.z() + 20; cellZ++) {
                double over = cellX + 0.5 - x;
                double across = cellZ + 0.5 - z;
                if (over * over + across * across <= 16.0 * 16.0) {
                    for (int cellY = 62; cellY <= 66; cellY++) {
                        within.add(new Cell(cellX, cellY, cellZ));
                    }
                }
            }
        }
        return within;
    }

    /**
     * At .75 and .75 of the block: their own column is 0.35 off, the next one over and the next one across both 0.79.
     * Of cells equally far, the smaller height difference first, up before down, then the lower x.
     */
    @Test
    void ofCellsEquallyFarFromWhereOneStandsTheTieGoesTheSameWay() {
        List<Cell> cells = NearbyCells.withinReachOf(10.75, 64, -4.25, 16, 2);
        assertEquals(List.of(
                SPOT, SPOT.offset(0, 1, 0), SPOT.offset(0, -1, 0), SPOT.offset(0, 2, 0), SPOT.offset(0, -2, 0),
                SPOT.offset(0, 0, 1), SPOT.offset(1, 0, 0),
                SPOT.offset(0, 1, 1), SPOT.offset(1, 1, 0),
                SPOT.offset(0, -1, 1), SPOT.offset(1, -1, 0)), cells.subList(0, 11));
    }

    @Test
    void theSamePlaceInABlockGivesTheSameOrder() {
        assertEquals(NearbyCells.withinReachOf(OFF_MIDDLE_X, 64, OFF_MIDDLE_Z, 16, 2),
                NearbyCells.withinReachOf(OFF_MIDDLE_X, 64, OFF_MIDDLE_Z, 16, 2));
    }

    /** In the middle of the block the distance to a column is its offset: 797 columns of 5 cells, by the rule's order. */
    @Test
    void fromTheMiddleOfABlockTheOrderIsByTheColumnsOffset() {
        List<Cell> cells = NearbyCells.withinReachOf(10.5, 64, -4.5, 16, 2);
        assertEquals(797 * 5, cells.size());
        assertEquals(byOffset(16), cells);
    }

    /** The whole order round a spot, for coming back after death and for walking out of where it cannot stand. */
    @Test
    void roundASpotTheOrderIsByTheColumnsOffset() {
        assertEquals(byOffset(3), NearbyCells.around(SPOT));
    }

    /**
     * Every cell whose column's offset from {@link #SPOT} is within {@code reach}, 2 up or down, in the rule's order:
     * the nearer column, the smaller height difference, up before down, the lower x, the lower z. Whole numbers only.
     */
    private static List<Cell> byOffset(int reach) {
        List<Cell> cells = new ArrayList<>();
        for (int over = -reach; over <= reach; over++) {
            for (int across = -reach; across <= reach; across++) {
                for (int up = -2; up <= 2; up++) {
                    if (over * over + across * across <= reach * reach) {
                        cells.add(SPOT.offset(over, up, across));
                    }
                }
            }
        }
        cells.sort(Comparator.<Cell>comparingInt(cell -> squared(cell.x() - SPOT.x()) + squared(cell.z() - SPOT.z()))
                .thenComparingInt(cell -> Math.abs(cell.y() - SPOT.y()))
                .thenComparingInt(cell -> -cell.y())
                .thenComparingInt(Cell::x)
                .thenComparingInt(Cell::z));
        return cells;
    }

    private static int squared(int blocks) {
        return blocks * blocks;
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
