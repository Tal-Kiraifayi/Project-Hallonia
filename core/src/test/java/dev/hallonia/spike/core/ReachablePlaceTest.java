package dev.hallonia.spike.core;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;

/**
 * {@link ReachablePlace}'s rule: the nearest standing place, in {@link NearbyCells}' order, that a body can get to in
 * one straight walk: no more than a jump above its feet or a safe drop below them, with nothing in the way between.
 * Floors are full blocks at height 0, so a body stands in cells at height 1 with its feet at 1.0.
 */
class ReachablePlaceTest {
    private static final String WORLD = "world";

    private static Position at(double x, double y, double z) {
        return new Position(WORLD, x, y, z);
    }

    private static BlockWorld floor() {
        return new BlockWorld().floor(-3, -3, 3, 3);
    }

    /** Fences everywhere: every floor is at 1.5. */
    private static BlockWorld fences() {
        BlockWorld terrain = new BlockWorld();
        for (int x = -3; x <= 3; x++) {
            for (int z = -3; z <= 3; z++) {
                terrain.block(x, 0, z, BlockWorld.FENCE);
            }
        }
        return terrain;
    }

    @Test
    void aBodyThatCanStandWhereItIsHasThatPlaceAsTheNearest() {
        assertEquals(Optional.of(new Cell(0, 1, 0)), ReachablePlace.nearestItCanGetTo(floor(), at(0.5, 1.0, 0.5)));
    }

    @Test
    void aBodyOverAHoleGoesToTheNearestPlaceBesideIt() {
        BlockWorld terrain = floor().remove(0, 0, 0);
        // The four places beside it are as near as each other: the lower x comes first.
        assertEquals(Optional.of(new Cell(-1, 1, 0)), ReachablePlace.nearestItCanGetTo(terrain, at(0.5, 1.0, 0.5)));
    }

    @Test
    void aBoardOnTheWayToTheNearestPlaceMakesItTakeTheNextNearest() {
        BlockWorld terrain = floor().remove(0, 0, 0).board(0, 1, 0, -1, 0);
        assertEquals(Optional.of(new Cell(0, 1, -1)), ReachablePlace.nearestItCanGetTo(terrain, at(0.5, 1.0, 0.5)));
    }

    @Test
    void aPlaceAJumpAboveItsFeetCanBeGotTo() {
        BlockWorld terrain = fences();
        // The floor is at 1.5, 1.0 above its feet: no more than a jump of 1.125.
        assertEquals(Optional.of(new Cell(0, 1, 0)), ReachablePlace.nearestItCanGetTo(terrain, at(0.5, 0.5, 0.5)));
    }

    @Test
    void aPlaceMoreThanAJumpAboveItsFeetCannotBeGotTo() {
        BlockWorld terrain = fences();
        // The floor is at 1.5, 1.3 above its feet: more than a jump.
        assertEquals(Optional.empty(), ReachablePlace.nearestItCanGetTo(terrain, at(0.5, 0.2, 0.5)));
    }

    @Test
    void aPlaceWithinASafeDropBelowItsFeetCanBeGotTo() {
        // The floor is at 1.0, 2.5 below its feet: no more than a safe drop of 3.
        assertEquals(Optional.of(new Cell(0, 1, 0)), ReachablePlace.nearestItCanGetTo(floor(), at(0.5, 3.5, 0.5)));
    }

    @Test
    void theWayUpIsLookedAtFromTheBodysOwnPlaceAtTheHigherFloor() {
        BlockWorld terrain = fences();
        ReachablePlace.nearestItCanGetTo(terrain, at(0.3, 1.0, 0.8));
        assertEquals(List.of(new BlockWorld.SweepFrom(0.3, 0.8, new Cell(0, 1, 0), 1.5)), terrain.sweepsAsked());
    }

    @Test
    void theWayDownIsLookedAtFromTheBodysOwnPlaceAtItsOwnHeight() {
        BlockWorld terrain = floor();
        ReachablePlace.nearestItCanGetTo(terrain, at(0.3, 2.5, 0.8));
        assertEquals(List.of(new BlockWorld.SweepFrom(0.3, 0.8, new Cell(0, 1, 0), 2.5)), terrain.sweepsAsked());
    }

    @Test
    void whereThereIsNoStandingPlaceWithinReachThereIsNone() {
        assertEquals(Optional.empty(), ReachablePlace.nearestItCanGetTo(new BlockWorld(), at(0.5, 1.0, 0.5)));
    }
}
