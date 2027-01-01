package dev.hallonia.spike.core;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

/**
 * Expectations: the ScreenReach Javadoc, the game's chest rule: less than 4.5 + 4 blocks from the eyes to the nearest
 * point of the body's box, another world always too far.
 */
class ScreenReachTest {
    private static final double WIDTH = 0.5;  // half is exact in binary, so "exactly at the limit" is exact
    private static final double HEIGHT = 1.8;
    /** The body's near face is this far along x from the origin: its middle is half a width further. */
    private static final double HALF = WIDTH / 2;

    private static Position eyes(String world, double x, double y, double z) {
        return new Position(world, x, y, z);
    }

    private static boolean coversBodyWhoseNearFaceIsAt(double gapX) {
        return ScreenReach.covers(eyes("w", 0, 1.0, 0), new Position("w", gapX + HALF, 0, 0), WIDTH, HEIGHT);
    }

    @Test
    void theLimitIsReachPlusFourBlocks() {
        assertEquals(8.5, ScreenReach.LIMIT);
    }

    @Test
    void aBodyRightBesideTheEyesIsCovered() {
        assertTrue(coversBodyWhoseNearFaceIsAt(0.5));
    }

    @Test
    void aBodyJustInsideTheLimitIsCovered() {
        assertTrue(coversBodyWhoseNearFaceIsAt(8.49));
    }

    @Test
    void aBodyExactlyAtTheLimitIsNotCovered() {
        assertFalse(coversBodyWhoseNearFaceIsAt(8.5));
    }

    @Test
    void aBodyJustBeyondTheLimitIsNotCovered() {
        assertFalse(coversBodyWhoseNearFaceIsAt(8.51));
    }

    @Test
    void heightCountsLikeAnyOtherWay() {
        Position feet = new Position("w", 0, 10.0, 0);
        assertFalse(ScreenReach.covers(eyes("w", 0, 1.5, 0), feet, WIDTH, HEIGHT));
        assertTrue(ScreenReach.covers(eyes("w", 0, 2.0, 0), feet, WIDTH, HEIGHT));
    }

    @Test
    void theNearestPointOfTheBoxCountsNotItsMiddle() {
        // The middle is 8.75 away, the near face 8.5: out; a middle at 8.74 puts the near face at 8.49: in.
        assertFalse(ScreenReach.covers(eyes("w", 0, 1.0, 0), new Position("w", 8.75, 0, 0), WIDTH, HEIGHT));
        assertTrue(ScreenReach.covers(eyes("w", 0, 1.0, 0), new Position("w", 8.74, 0, 0), WIDTH, HEIGHT));
    }

    @Test
    void anotherWorldIsAlwaysTooFar() {
        assertFalse(ScreenReach.covers(eyes("nether", 0, 1.0, 0), new Position("world", 0, 0, 0), WIDTH, HEIGHT));
    }
}
