package dev.hallonia.spike.core;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.HashSet;
import java.util.OptionalDouble;
import java.util.Set;
import org.junit.jupiter.api.Test;

/**
 * The straight way to a drop over a made-up flat floor at height 0: a column is open, or filled from the floor up by
 * a pillar or by leaves. Both stop a body; the answer for what is solid, given here as the game side gives it, calls a
 * pillar solid and leaves not, as a grown leaf is broken on the straight way. The body stands in the column at (0, 0).
 */
class StraightWayTest {
    private final Set<Long> pillars = new HashSet<>();
    private final Set<Long> leaves = new HashSet<>();
    /** Columns whose floor is one block up, at height 1: a step a body jumps onto, or drops off. */
    private final Set<Long> raised = new HashSet<>();

    private final Terrain floor = new Terrain() {
        @Override
        public OptionalDouble standingHeight(int x, int y, int z) {
            return isOpen(x, z) && y == floorOf(x, z) ? OptionalDouble.of(floorOf(x, z)) : OptionalDouble.empty();
        }

        @Override
        public boolean hasRoom(int x, int y, int z) {
            return isOpen(x, z) && y >= floorOf(x, z);
        }

        @Override
        public boolean hasRoomAcross(int x, int z, int dx, int dz, double feet) {
            return isOpen(x, z) && isOpen(x + dx, z + dz) && feet >= floorOf(x, z) && feet >= floorOf(x + dx, z + dz);
        }

        @Override
        public boolean hasRoomFrom(double x, double z, Cell to, double feet) {
            throw new UnsupportedOperationException("the straight way does not ask for room from where a body stands");
        }

        // The look down a column's five questions: the straight way never asks them.
        @Override
        public int lowestHeight() {
            throw new UnsupportedOperationException("the straight way does not ask the lowest height");
        }

        @Override
        public boolean isWater(int x, int y, int z) {
            throw new UnsupportedOperationException("the straight way does not ask for water");
        }

        @Override
        public boolean isHarmful(int x, int y, int z) {
            throw new UnsupportedOperationException("the straight way does not ask for harm");
        }

        @Override
        public boolean isInTheWay(int x, int y, int z) {
            throw new UnsupportedOperationException("the straight way does not ask what is in a falling body's way");
        }

        @Override
        public boolean hasRoomAt(int x, int z, double feet) {
            throw new UnsupportedOperationException("the straight way does not ask for room at a height");
        }
    };

    private int floorOf(int x, int z) {
        return raised.contains(key(x, z)) ? 1 : 0;
    }

    private boolean isOpen(int x, int z) {
        return !pillars.contains(key(x, z)) && !leaves.contains(key(x, z));
    }

    private static long key(int x, int z) {
        return ((long) x << 32) ^ (z & 0xffffffffL);
    }

    private boolean closed(double fromX, double fromZ, double toX, double toZ) {
        int startX = (int) Math.floor(fromX);
        int startZ = (int) Math.floor(fromZ);
        Cell start = new Cell(startX, floorOf(startX, startZ), startZ);
        return StraightWay.isClosedBySomethingSolid(floor, start, fromX, fromZ, toX, toZ,
                cell -> pillars.contains(key(cell.x(), cell.z())));
    }

    @Test
    void anOpenFloorIsOpen() {
        assertFalse(closed(0.5, 0.5, 4.5, 0.5));
    }

    @Test
    void aPillarOnTheLineClosesIt() {
        pillars.add(key(2, 0));
        assertTrue(closed(0.5, 0.5, 4.5, 0.5));
    }

    @Test
    void aPillarOnTheLineClosesItWalkedTheOtherWay() {
        pillars.add(key(2, 0));
        assertTrue(closed(4.5, 0.5, 0.5, 0.5));
    }

    @Test
    void aPillarOnASlantedLineClosesIt() {
        pillars.add(key(2, 1));
        assertTrue(closed(0.5, 0.5, 3.5, 1.7));
    }

    @Test
    void aPillarBesideTheLineLeavesItOpen() {
        pillars.add(key(2, 1));
        assertFalse(closed(0.5, 0.5, 4.5, 0.5));
    }

    @Test
    void theSpotsOwnColumnIsNotAsked() {
        pillars.add(key(2, 0));
        assertFalse(closed(0.5, 0.5, 2.3, 0.6));
    }

    @Test
    void grownLeavesOnTheLineLeaveItOpen() {
        leaves.add(key(2, 0));
        assertFalse(closed(0.5, 0.5, 4.5, 0.5));
    }

    @Test
    void aPillarPastGrownLeavesClosesIt() {
        leaves.add(key(2, 0));
        pillars.add(key(3, 0));
        assertTrue(closed(0.5, 0.5, 4.5, 0.5));
    }

    @Test
    void aSpotInTheColumnItStandsInIsOpen() {
        pillars.add(key(1, 0));
        assertFalse(closed(0.2, 0.5, 0.8, 0.5));
    }

    @Test
    void aDiagonalThroughTwoBordersAtOnceIsOneStepAcrossTheCorner() {
        pillars.add(key(1, 1));
        assertTrue(closed(0.5, 0.5, 2.5, 2.5));
    }

    @Test
    void aDiagonalThroughTwoBordersAtOnceOverOpenFloorIsOpen() {
        assertFalse(closed(0.5, 0.5, 3.5, 3.5));
    }

    /** Known issue HAL-DEF-12, case 2: the corner where two solid columns meet, on an exact diagonal. */
    @Test
    void theCornerWhereTwoPillarsMeetClosesIt() {
        pillars.add(key(1, 0));
        pillars.add(key(0, 1));
        assertTrue(closed(0.5, 0.5, 2.5, 2.5));
    }

    /** Known issue HAL-DEF-12, case 3: a body 0.2 from its column's edge reaches 0.1 into the next column. */
    @Test
    void aPillarOnlyTheBodysSideMeetsClosesIt() {
        pillars.add(key(2, 1));
        assertTrue(closed(0.5, 0.8, 4.5, 0.8));
    }

    @Test
    void aPillarOnlyTheBodysOtherSideMeetsClosesIt() {
        pillars.add(key(2, -1));
        assertTrue(closed(0.5, 0.2, 4.5, 0.2));
    }

    @Test
    void aPillarOnlyTheBodysSideMeetsClosesItOnASlantedLine() {
        pillars.add(key(3, 1));
        assertTrue(closed(0.5, 0.8, 4.5, 0.9));
    }

    @Test
    void aPillarJustOutOfTheBodysWidthLeavesItOpen() {
        pillars.add(key(2, 1));
        assertFalse(closed(0.5, 0.69, 4.5, 0.69));
    }

    @Test
    void aPillarBesideTheSpotsOwnColumnLeavesItOpen() {
        pillars.add(key(2, 1));
        assertFalse(closed(0.5, 0.8, 2.5, 0.8));
    }

    @Test
    void aSpotOnTheBorderBeyondAPillarIsInTheColumnPastIt() {
        pillars.add(key(2, 0));
        assertTrue(closed(0.5, 0.5, 3.0, 0.5));
    }

    @Test
    void aSpotOnThePillarsNearBorderIsInThePillarsColumn() {
        pillars.add(key(2, 0));
        assertFalse(closed(0.5, 0.5, 2.0, 0.5));
    }

    @Test
    void aStartOnABorderWalkingBackStepsIntoTheColumnBehindAtOnce() {
        pillars.add(key(0, 0));
        assertTrue(closed(1.0, 0.5, -2.5, 0.5));
    }

    @Test
    void aSpotOneStepUpIsOpen() {
        for (int x = 1; x <= 4; x++) {
            raised.add(key(x, 0));
        }
        assertFalse(closed(0.5, 0.5, 4.5, 0.5));
    }

    @Test
    void aPillarPastAStepUpClosesIt() {
        for (int x = 1; x <= 4; x++) {
            raised.add(key(x, 0));
        }
        pillars.add(key(3, 0));
        assertTrue(closed(0.5, 0.5, 4.5, 0.5));
    }

    @Test
    void aPillarPastAStepDownClosesIt() {
        raised.add(key(0, 0));
        pillars.add(key(3, 0));
        assertTrue(closed(0.5, 0.5, 4.5, 0.5));
    }
}
