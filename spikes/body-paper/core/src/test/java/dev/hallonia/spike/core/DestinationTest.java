package dev.hallonia.spike.core;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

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
}
