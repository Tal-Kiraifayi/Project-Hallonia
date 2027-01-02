package dev.hallonia.spike.core;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;

/** Expectations: {@link Destination#near}, measured across from the cell's middle, with whole blocks of height. */
class DestinationTest {
    /** A leader standing at the middle of cell (0, 1, 0), and a follow stop distance of 3. */
    private final Destination nearLeader = Destination.near(0.5, 1.0, 0.5, 3.0, 1);

    @Test
    void aCellWithinTheRadiusIsThere() {
        assertTrue(nearLeader.isReachedAt(new Cell(3, 1, 0)));
        assertTrue(nearLeader.isReachedAt(new Cell(2, 1, 2)));
    }

    @Test
    void aCellBeyondTheRadiusIsNot() {
        assertFalse(nearLeader.isReachedAt(new Cell(4, 1, 0)));
        assertFalse(nearLeader.isReachedAt(new Cell(3, 1, 3)));
    }

    @Test
    void oneBlockAboveOrBelowIsThereAndTwoIsNot() {
        assertTrue(nearLeader.isReachedAt(new Cell(1, 2, 0)));
        assertTrue(nearLeader.isReachedAt(new Cell(1, 0, 0)));
        assertFalse(nearLeader.isReachedAt(new Cell(1, 3, 0)));
        assertFalse(nearLeader.isReachedAt(new Cell(1, -1, 0)));
    }

    @Test
    void aLeaderOnASlabIsInTheBlockBelowTheirFeet() {
        Destination onSlab = Destination.near(0.5, 1.5, 0.5, 3.0, 0);
        assertTrue(onSlab.isReachedAt(new Cell(1, 1, 0)));
    }

    @Test
    void theEstimateIsWhatIsLeftAcrossToTheCircle() {
        assertEquals(0.0, nearLeader.estimateFrom(new Cell(2, 1, 0)));
        assertEquals(7.0, nearLeader.estimateFrom(new Cell(10, 1, 0)));
    }

    @Test
    void theEstimateIsNeverMoreThanTheWalkLeft() {
        for (int x = -12; x <= 12; x++) {
            for (int z = -12; z <= 12; z++) {
                Cell from = new Cell(x, 1, z);
                double straightAcross = Math.max(0.0, Math.hypot(x, z) - 3.0);
                assertTrue(nearLeader.estimateFrom(from) <= straightAcross + 1e-9, "from " + from);
            }
        }
    }

    /** Up or down beyond the slack is walked too: a leader 30 blocks across and 30 up is 27.5 across and 29 up from the nearest cell that is there. */
    @Test
    void theEstimateCountsTheHeightLeftBeyondTheSlack() {
        Destination highUp = Destination.near(30.5, 31.0, 0.5, 2.5, 1);
        assertEquals(Math.hypot(27.5, 29.0), highUp.estimateFrom(new Cell(0, 1, 0)), 1e-9);
        assertEquals(27.5, highUp.estimateFrom(new Cell(0, 30, 0)), 1e-9);
    }

    /** Admissible with height: from every cell, never more than the straight line to the nearest cell that is there. */
    @Test
    void theEstimateIsNeverMoreThanTheStraightLineToAnyCellThatIsThere() {
        for (int x = -8; x <= 8; x++) {
            for (int y = -6; y <= 8; y++) {
                for (int z = -8; z <= 8; z++) {
                    Cell from = new Cell(x, y, z);
                    double nearest = Double.MAX_VALUE;
                    for (int tx = -4; tx <= 4; tx++) {
                        for (int ty = -1; ty <= 3; ty++) {
                            for (int tz = -4; tz <= 4; tz++) {
                                Cell there = new Cell(tx, ty, tz);
                                if (nearLeader.isReachedAt(there)) {
                                    nearest = Math.min(nearest, from.distanceTo(there));
                                }
                            }
                        }
                    }
                    assertTrue(nearLeader.estimateFrom(from) <= nearest + 1e-9, "from " + from);
                }
            }
        }
    }

    /** The cells it lists are the cells it is reached at, each once, also round a point that is no cell's middle. */
    @Test
    void theCellsAreAllThoseItIsReachedAt() {
        for (Destination there : List.of(nearLeader, Destination.near(0.5, 1.0, 0.5, 0.0, 0),
                Destination.near(-3.2, 1.9, 2.05, 2.5, 1), Destination.near(0.0, -1.0, 0.0, 0.8, 2))) {
            List<Cell> expected = new ArrayList<>();
            for (int x = -10; x <= 10; x++) {
                for (int y = -6; y <= 6; y++) {
                    for (int z = -10; z <= 10; z++) {
                        Cell cell = new Cell(x, y, z);
                        if (there.isReachedAt(cell)) {
                            expected.add(cell);
                        }
                    }
                }
            }
            assertFalse(expected.isEmpty());
            assertEquals(expected, there.cells().orElseThrow());
        }
    }

    @Test
    void tooManyCellsAreNotListed() {
        assertEquals(Optional.empty(), Destination.near(0.5, 1.0, 0.5, 30.0, 1).cells());
    }
}
