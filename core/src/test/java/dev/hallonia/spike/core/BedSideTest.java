package dev.hallonia.spike.core;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;

/**
 * Expectations, from the lying-down design (docs/lie-down-in-a-bed-design.md, D2 to D4): a cell beside a bed shares a
 * side with either half of it and has a standing place at the bed's height or a block up or down; of those the one
 * nearest the body is taken; the foot end counts; a body has arrived only when it stands, on the ground, in such a
 * cell; and no way is any of the design's four.
 */
class BedSideTest {
    /** A bed whose head is at (6, 1, 5) and whose foot is at (5, 1, 5): its head points east, towards +x. */
    private static final Cell HEAD = new Cell(6, 1, 5);

    private static BlockWorld openFloor() {
        return new BlockWorld().floor(-10, -10, 20, 20);
    }

    @Test
    void onOpenFloorSixCellsShareASideWithAHalf() {
        List<Cell> beside = BedSide.cellsBeside(openFloor(), HEAD, 1, 0);
        assertEquals(6, beside.size());
        assertTrue(beside.containsAll(List.of(new Cell(7, 1, 5), new Cell(6, 1, 4), new Cell(6, 1, 6),
                new Cell(4, 1, 5), new Cell(5, 1, 4), new Cell(5, 1, 6))));
    }

    @Test
    void theBedsOwnTwoHalvesAreNeverBesideIt() {
        List<Cell> beside = BedSide.cellsBeside(openFloor(), HEAD, 1, 0);
        assertFalse(beside.contains(HEAD));
        assertFalse(beside.contains(new Cell(5, 1, 5)));
    }

    @Test
    void aWallAtThePillowLeavesTheOtherCells() {
        BlockWorld world = openFloor().fill(7, 1, 5, 7, 2, 5);
        List<Cell> beside = BedSide.cellsBeside(world, HEAD, 1, 0);
        assertEquals(5, beside.size());
        assertFalse(beside.contains(new Cell(7, 1, 5)));
    }

    @Test
    void aBedInAnAlcoveCanBeReachedFromTheFootEndAlone() {
        BlockWorld world = openFloor().fill(7, 1, 5, 7, 2, 5).fill(5, 1, 4, 6, 2, 4).fill(5, 1, 6, 6, 2, 6);
        assertEquals(List.of(new Cell(4, 1, 5)), BedSide.cellsBeside(world, HEAD, 1, 0));
    }

    @Test
    void aBedPointingNorthHasItsFootToTheSouth() {
        Cell head = new Cell(5, 1, 5);
        List<Cell> beside = BedSide.cellsBeside(openFloor(), head, 0, -1);
        assertEquals(6, beside.size());
        assertTrue(beside.contains(new Cell(5, 1, 7)));
        assertTrue(beside.contains(new Cell(5, 1, 4)));
    }

    @Test
    void aStandingPlaceOneBlockUpCounts() {
        BlockWorld world = openFloor().solid(6, 1, 4);
        List<Cell> beside = BedSide.cellsBeside(world, HEAD, 1, 0);
        assertEquals(6, beside.size());
        assertTrue(beside.contains(new Cell(6, 2, 4)));
    }

    @Test
    void aStandingPlaceOneBlockDownCounts() {
        BlockWorld world = openFloor().remove(7, 0, 5).solid(7, -1, 5);
        List<Cell> beside = BedSide.cellsBeside(world, HEAD, 1, 0);
        assertEquals(6, beside.size());
        assertTrue(beside.contains(new Cell(7, 0, 5)));
    }

    @Test
    void aStandingPlaceTwoBlocksUpIsNotBesideTheBed() {
        BlockWorld world = openFloor().fill(6, 1, 4, 6, 2, 4);
        assertFalse(BedSide.cellsBeside(world, HEAD, 1, 0).contains(new Cell(6, 3, 4)));
        assertEquals(5, BedSide.cellsBeside(world, HEAD, 1, 0).size());
    }

    @Test
    void ofTheCellsBesideTheNearestTheBodyIsTaken() {
        assertEquals(Optional.of(new Cell(4, 1, 5)), BedSide.nearest(openFloor(), HEAD, 1, 0, -5.0, 1.0, 5.5));
        assertEquals(Optional.of(new Cell(7, 1, 5)), BedSide.nearest(openFloor(), HEAD, 1, 0, 15.0, 1.0, 5.5));
        assertEquals(Optional.of(new Cell(6, 1, 6)), BedSide.nearest(openFloor(), HEAD, 1, 0, 6.5, 1.0, 12.5));
    }

    @Test
    void withNoStandingPlaceBesideThereIsNoNearest() {
        BlockWorld world = new BlockWorld();
        assertEquals(Optional.empty(), BedSide.nearest(world, HEAD, 1, 0, 0.0, 1.0, 0.0));
    }

    @Test
    void aFeetCellInTheBesideColumnsAtTheBedsHeightIsBeside() {
        assertTrue(BedSide.isBeside(openFloor(), HEAD, 1, 0, new Cell(4, 1, 5)));
        assertTrue(BedSide.isBeside(openFloor(), HEAD, 1, 0, new Cell(6, 1, 4)));
    }

    @Test
    void theNextColumnOutIsNotBeside() {
        assertFalse(BedSide.isBeside(openFloor(), HEAD, 1, 0, new Cell(3, 1, 5)));
        assertFalse(BedSide.isBeside(openFloor(), HEAD, 1, 0, new Cell(8, 1, 5)));
        assertFalse(BedSide.isBeside(openFloor(), HEAD, 1, 0, new Cell(6, 1, 3)));
    }

    @Test
    void aBodyOnTheGroundUnderABedOnAPlatformIsNotBeside() {
        Cell high = new Cell(6, 5, 5);
        BlockWorld world = openFloor().fill(3, 4, 3, 9, 4, 7);
        assertTrue(BedSide.isBeside(world, high, 1, 0, new Cell(4, 5, 5)));
        assertFalse(BedSide.isBeside(world, high, 1, 0, new Cell(4, 1, 5)));
    }

    @Test
    void aCellWithNoStandingPlaceIsNotBesideEvenInTheRightColumn() {
        BlockWorld world = openFloor().solid(4, 1, 5);
        assertFalse(BedSide.isBeside(world, HEAD, 1, 0, new Cell(4, 1, 5)));
    }

    @Test
    void itHasArrivedOnlyWhenTheWalkAnsweredStandsOnTheGroundAndIsInPlace() {
        assertTrue(BedSide.hasArrived(true, false, true, true));
        assertFalse(BedSide.hasArrived(false, false, true, true));
        assertFalse(BedSide.hasArrived(true, true, true, true));
        assertFalse(BedSide.hasArrived(true, false, false, true));
        assertFalse(BedSide.hasArrived(true, false, true, false));
    }

    @Test
    void noWayIsAnyOfTheFourOfTheDesign() {
        assertTrue(BedSide.hasNoWay(false, false, false, false, false, true, false));
        assertTrue(BedSide.hasNoWay(true, true, false, false, true, true, false));
        assertTrue(BedSide.hasNoWay(true, false, true, false, true, true, false));
        assertTrue(BedSide.hasNoWay(true, false, false, false, false, true, false));
    }

    // Rule (issue 45): at a shut door that waits for its owner's hands, which stay as they are until the owner gets up.
    // Catches: a copy in which it stands at that door all night.
    @Test
    void waitingAtADoorIsNoWayToABed() {
        assertTrue(BedSide.hasNoWay(true, false, false, true, true, true, false));
    }

    @Test
    void onlyABodyThatStandsOnTheGroundAndHasNotArrivedIsOnTheWrongFloor() {
        assertTrue(BedSide.isOnTheWrongFloor(true, false, true, false));
        assertFalse(BedSide.isOnTheWrongFloor(false, false, true, false));
        assertFalse(BedSide.isOnTheWrongFloor(true, true, true, false));
        assertFalse(BedSide.isOnTheWrongFloor(true, false, false, false));
        assertFalse(BedSide.isOnTheWrongFloor(true, false, true, true));
    }

    @Test
    void aBodyOnItsWayInTheAirOrArrivedHasNoWayYet() {
        assertFalse(BedSide.hasNoWay(true, false, false, false, true, true, false));
        assertFalse(BedSide.hasNoWay(true, false, false, false, false, false, false));
        assertFalse(BedSide.hasNoWay(true, false, false, false, false, true, true));
    }
}
