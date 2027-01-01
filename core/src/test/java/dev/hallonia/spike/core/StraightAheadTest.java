package dev.hallonia.spike.core;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

/**
 * Expectations: the column a body walking straight enters next is read off the line it walks, not rounded to one of
 * eight directions; the step into it is one {@link Steps} allows, by the game's numbers (a jump of 1.125, a drop of
 * three cells), or the way ahead is not open.
 */
class StraightAheadTest {
    private static final Cell HERE = new Cell(0, 1, 0);

    @Test
    void itLooksHalfABlockAhead() {
        assertEquals(0.5, StraightAhead.LOOK_AHEAD);
    }

    @Test
    void halfABlockFromTheEdgeOfItsColumnItStaysInIt() {
        assertEquals(new StraightAhead(0, 0), StraightAhead.towards(0.4, 0.5, 10.4, 0.5));
    }

    @Test
    void fromTheMiddleOfItsColumnItLooksIntoTheNext() {
        assertEquals(new StraightAhead(1, 0), StraightAhead.towards(0.5, 0.5, 10.5, 0.5));
    }

    @Test
    void atASlantTheLineIsFollowedNotTheNearestOfEightDirections() {
        // 17 degrees off east, so the nearest of the eight directions is east; the line crosses into the column south.
        StraightAhead ahead = StraightAhead.towards(0.5, 0.9, 20.5, 6.9);
        assertEquals(new StraightAhead(0, 1), ahead);
    }

    @Test
    void acrossACornerItIsADiagonal() {
        assertEquals(new StraightAhead(1, 1), StraightAhead.towards(0.8, 0.8, 10.8, 10.8));
    }

    @Test
    void anAimNearerThanTheLookAheadIsLookedAtItself() {
        assertEquals(new StraightAhead(0, 0), StraightAhead.towards(0.5, 0.5, 0.7, 0.5));
    }

    @Test
    void itsOwnColumnIsAlwaysOpen() {
        BlockWorld world = new BlockWorld().floor(-1, -1, 2, 1).block(1, 1, 0, BlockWorld.FENCE);
        assertTrue(new StraightAhead(0, 0).isOpenFrom(world, HERE));
    }

    @Test
    void openGroundAheadIsOpen() {
        BlockWorld world = new BlockWorld().floor(-1, -1, 2, 1);
        assertTrue(new StraightAhead(1, 0).isOpenFrom(world, HERE));
    }

    @Test
    void aFenceAheadIsNotOpen() {
        BlockWorld world = new BlockWorld().floor(-1, -1, 2, 1).block(1, 1, 0, BlockWorld.FENCE);
        assertFalse(new StraightAhead(1, 0).isOpenFrom(world, HERE));
    }

    @Test
    void aFenceAcrossTheSlantIsNotOpenThoughTheWayEastIs() {
        BlockWorld world = new BlockWorld().floor(-1, -1, 3, 2).block(0, 1, 1, BlockWorld.FENCE).block(1, 1, 1, BlockWorld.FENCE);
        assertTrue(new StraightAhead(1, 0).isOpenFrom(world, HERE));
        assertFalse(StraightAhead.towards(0.5, 0.9, 20.5, 6.9).isOpenFrom(world, HERE));
    }

    @Test
    void aStepOfOneBlockAheadIsOpen() {
        BlockWorld world = new BlockWorld().floor(-1, -1, 2, 1).solid(1, 1, 0);
        assertTrue(new StraightAhead(1, 0).isOpenFrom(world, HERE));
    }

    @Test
    void aDropOfThreeAheadIsOpenAndADropOfFourIsNot() {
        BlockWorld three = new BlockWorld().floor(-1, -1, 0, 1).fill(1, -3, -1, 2, -3, 1);
        BlockWorld four = new BlockWorld().floor(-1, -1, 0, 1).fill(1, -4, -1, 2, -4, 1);
        assertTrue(new StraightAhead(1, 0).isOpenFrom(three, HERE));
        assertFalse(new StraightAhead(1, 0).isOpenFrom(four, HERE));
    }

    @Test
    void aCornerCutPastAFenceIsNotOpen() {
        BlockWorld world = new BlockWorld().floor(-1, -1, 2, 2).block(1, 1, 0, BlockWorld.FENCE);
        assertFalse(new StraightAhead(1, 1).isOpenFrom(world, HERE));
    }
}
