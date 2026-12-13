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

    private final Terrain floor = new Terrain() {
        @Override
        public OptionalDouble standingHeight(int x, int y, int z) {
            return y == 0 && isOpen(x, z) ? OptionalDouble.of(0.0) : OptionalDouble.empty();
        }

        @Override
        public boolean hasRoom(int x, int y, int z) {
            return isOpen(x, z);
        }

        @Override
        public boolean hasRoomAcross(int x, int z, int dx, int dz, double feet) {
            return isOpen(x, z) && isOpen(x + dx, z + dz);
        }
    };

    private boolean isOpen(int x, int z) {
        return !pillars.contains(key(x, z)) && !leaves.contains(key(x, z));
    }

    private static long key(int x, int z) {
        return ((long) x << 32) ^ (z & 0xffffffffL);
    }

    private boolean closed(double fromX, double fromZ, double toX, double toZ) {
        Cell start = new Cell((int) Math.floor(fromX), 0, (int) Math.floor(fromZ));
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
}
