package dev.hallonia.spike.core;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.List;
import org.junit.jupiter.api.Test;

/** Expectations: the DiscColumns Javadoc (distance at most the range, ordered by dx then dz). */
class DiscColumnsTest {
    @Test
    void rangeZeroIsTheCentreOnly() {
        assertEquals(List.of(new Cell(0, 0, 0)), DiscColumns.offsets(0));
    }

    @Test
    void rangeOneIsThePlusInOrder() {
        assertEquals(List.of(new Cell(-1, 0, 0), new Cell(0, 0, -1), new Cell(0, 0, 0), new Cell(0, 0, 1),
                new Cell(1, 0, 0)), DiscColumns.offsets(1));
    }

    @Test
    void aFractionalRangeReachesTheWholeBlockAboveButKeepsToTheDistance() {
        // 1.5 rounds up to 2, but (2,0) is 2.0 away: out; the corners (1,1) at 1.414 are in.
        assertEquals(9, DiscColumns.offsets(1.5).size());
        assertEquals(new Cell(-1, 0, -1), DiscColumns.offsets(1.5).get(0));
    }
}
