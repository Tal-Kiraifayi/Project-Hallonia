package dev.hallonia.spike.core;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

/**
 * Expectations: Reach Javadoc (nearest point of the block's cube less than 4.5 from the eyes) and the
 * out-of-reach check in GatherChecks (a 10-log trunk: the lowest 7 are cut from the ground).
 */
class ReachTest {
    private static final double PLAYER_EYE_HEIGHT = 1.62;

    @Test
    void reachIsFourAndAHalfBlocks() {
        assertEquals(4.5, Reach.BLOCK_REACH);
    }

    @Test
    void aBlockTheEyesAreInsideIsInReach() {
        assertTrue(Reach.covers(0.5, 0.5, 0.5, 0, 0, 0));
    }

    @Test
    void aBlockWhoseNearFaceIsExactlyAtReachIsOutOfReach() {
        assertFalse(Reach.covers(0.5, 0.5, 0.5, 5, 0, 0));
    }

    @Test
    void aBlockWhoseNearFaceIsJustInsideReachIsInReach() {
        assertTrue(Reach.covers(0.51, 0.5, 0.5, 5, 0, 0));
    }

    @Test
    void reachIsMeasuredToTheNearFaceAndNotTheCentre() {
        assertTrue(Reach.covers(0.0, 0.5, 0.5, 4, 0, 0));
    }

    @Test
    void aBlockBehindTheEyesIsMeasuredToItsNearFaceToo() {
        assertTrue(Reach.covers(0.5, 0.5, 0.5, -4, 0, 0));
        assertFalse(Reach.covers(0.5, 0.5, 0.5, -5, 0, 0));
    }

    @Test
    void aBlockAboveIsMeasuredToItsUnderside() {
        assertTrue(Reach.covers(0.5, 0.5, 0.5, 0, 4, 0));
        assertFalse(Reach.covers(0.5, 0.5, 0.5, 0, 5, 0));
    }

    @Test
    void distanceIsStraightLineAcrossAxesAndNotPerAxis() {
        assertTrue(Reach.covers(0.0, 0.0, 0.0, 2, 2, 2));
        assertFalse(Reach.covers(0.0, 0.0, 0.0, 3, 3, 3));
    }

    @Test
    void fromTheGroundTheSeventhLogOfATrunkIsInReach() {
        assertTrue(Reach.covers(0.5, PLAYER_EYE_HEIGHT, 0.5, 0, 6, 0));
    }

    @Test
    void fromTheGroundTheEighthLogOfATrunkIsOutOfReach() {
        assertFalse(Reach.covers(0.5, PLAYER_EYE_HEIGHT, 0.5, 0, 7, 0));
    }
}
