package dev.hallonia.spike.core;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import org.junit.jupiter.api.Test;

/**
 * Positions, standing places and the join rule's reading of a position. Expectations are the game's own measures as the
 * Paper adapter reads them today ({@code Location#getBlockX}, {@code Location#distanceSquared}, {@code Location#add}),
 * worked by hand.
 */
class PositionTest {
    private static final String WORLD = "world";

    /** Each coordinate rounded down, below zero too: -0.5 is in block -1. */
    @Test
    void theCellIsTheBlockTheCoordinatesAreIn() {
        assertEquals(new Cell(1, 64, -1), new Position(WORLD, 1.5, 64.0, -0.5).cell());
    }

    @Test
    void theSquareOfTheDistanceCountsHeight() {
        assertEquals(9.0, new Position(WORLD, 0.0, 0.0, 0.0).squaredDistanceTo(new Position(WORLD, 1.0, 2.0, 2.0)));
    }

    /** As {@code Location#distanceSquared} refuses two worlds. */
    @Test
    void positionsInTwoWorldsHaveNoDistance() {
        Position here = new Position(WORLD, 0.0, 0.0, 0.0);
        Position there = new Position("world_nether", 0.0, 0.0, 0.0);
        assertThrows(IllegalArgumentException.class, () -> here.squaredDistanceTo(there));
    }

    @Test
    void aPositionNeedsAWorld() {
        assertThrows(NullPointerException.class, () -> new Position(null, 0.0, 0.0, 0.0));
    }

    @Test
    void anOffsetMovesEachCoordinateInTheSameWorld() {
        assertEquals(new Position(WORLD, -1.5, 65.0, 2.5), new Position(WORLD, 0.5, 64.0, 0.5).offset(-2.0, 1.0, 2.0));
    }

    /** The middle of a block, at the height given, keeps the world and the facing. */
    @Test
    void theMiddleOfABlockKeepsTheWorldAndTheFacing() {
        Facing facing = new Facing(180.0F, 0.0F);
        Standing spot = new Standing(new Position(WORLD, 0.3, 70.0, 2.9), facing);
        assertEquals(new Standing(new Position(WORLD, -3.5, 64.5, 7.5), facing), spot.atMiddle(-4, 64.5, 7));
    }

    @Test
    void aStandingPlaceNeedsAPositionAndAFacing() {
        assertThrows(NullPointerException.class, () -> new Standing(null, new Facing(0.0F, 0.0F)));
        assertThrows(NullPointerException.class, () -> new Standing(new Position(WORLD, 0.0, 0.0, 0.0), null));
    }

    /** The join rule reads a position as its world's name and where it is across, height left out. */
    @Test
    void theJoinRuleReadsAPositionAcross() {
        assertEquals(new JoinRule.Spot(WORLD, 1.5, -0.5), JoinRule.Spot.of(new Position(WORLD, 1.5, 64.0, -0.5)));
    }
}
