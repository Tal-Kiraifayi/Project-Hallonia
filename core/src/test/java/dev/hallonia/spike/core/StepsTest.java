package dev.hallonia.spike.core;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Optional;
import java.util.Random;
import org.junit.jupiter.api.Test;

/** Expectations: the game's numbers in {@link Steps} (jump 1.125, step 0.6, safe drop 3) and its corner rule. */
class StepsTest {
    private static final Cell HERE = new Cell(0, 1, 0);

    @Test
    void theGamesNumbers() {
        assertEquals(1.125, Steps.JUMP_HEIGHT);
        assertEquals(0.6, Steps.STEP_HEIGHT);
        assertEquals(3, Steps.SAFE_DROP);
    }

    @Test
    void aLevelStepStaysLevel() {
        BlockWorld world = new BlockWorld().floor(-1, -1, 1, 1);
        assertEquals(Optional.of(new Cell(1, 1, 0)), Steps.next(world, HERE, 1, 0));
    }

    @Test
    void aBlockAheadIsAClimb() {
        BlockWorld world = new BlockWorld().floor(-1, -1, 2, 1).solid(1, 1, 0);
        Optional<Cell> ahead = Steps.next(world, HERE, 1, 0);
        assertEquals(Optional.of(new Cell(1, 2, 0)), ahead);
        assertTrue(Steps.isClimb(HERE, ahead.orElseThrow()));
    }

    @Test
    void aFenceAheadIsNoStepAtAll() {
        BlockWorld world = new BlockWorld().floor(-1, -1, 2, 1).block(1, 1, 0, BlockWorld.FENCE);
        assertEquals(Optional.empty(), Steps.next(world, HERE, 1, 0));
    }

    @Test
    void aWallTwoHighAheadIsNoStepAtAll() {
        BlockWorld world = new BlockWorld().floor(-1, -1, 2, 1).wall(1, 0, 1, 0);
        assertEquals(Optional.empty(), Steps.next(world, HERE, 1, 0));
    }

    @Test
    void aLevelStepIsNoClimb() {
        assertFalse(Steps.isClimb(HERE, new Cell(1, 1, 0)));
        assertFalse(Steps.isClimb(HERE, new Cell(1, 0, 0)));
    }

    @Test
    void aCornerIsNotCutPastABlockOnEitherSide() {
        BlockWorld world = new BlockWorld().floor(-1, -1, 1, 1).wall(0, 1, 0, 1);
        assertEquals(Optional.empty(), Steps.next(world, HERE, 1, 1));
        assertEquals(Optional.of(new Cell(1, 1, -1)), Steps.next(world, HERE, 1, -1));
    }

    @Test
    void aDropIsTakenToTheFirstFloorBelow() {
        BlockWorld world = new BlockWorld().floor(-1, -1, 0, 1).fill(1, -2, -1, 1, -2, 1);
        assertEquals(Optional.of(new Cell(1, -1, 0)), Steps.next(world, HERE, 1, 0));
    }

    @Test
    void aDropOfThreeBlocksCountedByBlockButMoreFromFloorToFloorIsNotTaken() {
        BlockWorld world = new BlockWorld().block(0, 0, 0, 1.5).solid(1, -3, 0);
        assertEquals(Optional.empty(), Steps.next(world, HERE, 1, 0));
    }

    @Test
    void aDropOfExactlyThreeFromFloorToFloorIsTakenFromARaisedFloor() {
        BlockWorld world = new BlockWorld().block(0, 0, 0, 1.5).block(1, -3, 0, 1.5);
        assertEquals(Optional.of(new Cell(1, -2, 0)), Steps.next(world, HERE, 1, 0));
    }

    @Test
    void aDropOfExactlyThreeFromFloorToFloorIsTaken() {
        BlockWorld world = new BlockWorld().floor(-1, -1, 0, 1).fill(1, -3, -1, 1, -3, 1);
        assertEquals(Optional.of(new Cell(1, -2, 0)), Steps.next(world, HERE, 1, 0));
    }

    @Test
    void aBlockHigherIsAJump() {
        BlockWorld world = new BlockWorld().floor(-1, -1, 2, 1).solid(1, 1, 0);
        assertTrue(Steps.needsJump(world, HERE, new Cell(1, 2, 0)));
    }

    @Test
    void aRiseNoHigherThanAStepIsNoJump() {
        BlockWorld world = new BlockWorld().floor(-1, -1, 2, 1).block(1, 0, 0, 1.5).block(2, 0, 0, 1.75);
        assertFalse(Steps.needsJump(world, HERE, new Cell(1, 1, 0)));
        assertTrue(Steps.needsJump(world, HERE, new Cell(2, 1, 0)));
    }

    @Test
    void aStepDownIsNoJump() {
        BlockWorld world = new BlockWorld().floor(-1, -1, 2, 1).fill(1, -1, 0, 1, -1, 0).remove(1, 0, 0);
        assertFalse(Steps.needsJump(world, HERE, new Cell(1, 0, 0)));
    }

    @Test
    void aBoardOnTheEdgeAheadIsNoStepAtAll() {
        BlockWorld world = new BlockWorld().floor(-1, -1, 2, 1).board(1, 1, 0, -1, 0);
        assertEquals(Optional.empty(), Steps.next(world, HERE, 1, 0));
        assertEquals(Optional.empty(), Steps.next(world, new Cell(1, 1, 0), -1, 0));
    }

    @Test
    void aBoardAlongsideIsWalkedPast() {
        BlockWorld world = new BlockWorld().floor(-1, -1, 2, 1).boards(0, 0, 1, 0, 1, 0, 1);
        assertEquals(Optional.of(new Cell(1, 1, 0)), Steps.next(world, HERE, 1, 0));
    }

    @Test
    void aCornerIsNotCutPastTheEndOfABoard() {
        BlockWorld world = new BlockWorld().floor(-1, -1, 2, 2).board(1, 1, 0, 0, 1);
        assertEquals(Optional.empty(), Steps.next(world, HERE, 1, 1));
        assertEquals(Optional.of(new Cell(1, 1, -1)), Steps.next(world, HERE, 1, -1));
    }

    @Test
    void aBoardUnderTheFloorDoesNotStopAStep() {
        BlockWorld world = new BlockWorld().floor(-1, -1, 2, 1).board(0, 0, 0, 1, 0);
        assertEquals(Optional.of(new Cell(1, 1, 0)), Steps.next(world, HERE, 1, 0));
    }

    @Test
    void aJumpOntoABlockIsNotTakenAcrossABoardAtThatHeight() {
        BlockWorld world = new BlockWorld().floor(-1, -1, 2, 1).solid(1, 1, 0).board(0, 2, 0, 1, 0);
        assertEquals(Optional.empty(), Steps.next(world, HERE, 1, 0));
    }

    @Test
    void aDropIsNotTakenAcrossABoard() {
        BlockWorld world = new BlockWorld().floor(-1, -1, 0, 1).fill(1, -2, -1, 1, -2, 1).board(0, 1, 0, 1, 0);
        assertEquals(Optional.empty(), Steps.next(world, HERE, 1, 0));
    }

    @Test
    void aDiagonalJumpOntoABlockIsNotTakenPastABlockBesideItAtJumpHeight() {
        BlockWorld world = new BlockWorld().floor(-1, -1, 2, 2).solid(1, 1, 1).solid(1, 3, 0);
        assertEquals(Optional.empty(), Steps.next(world, HERE, 1, 1));
    }

    @Test
    void aDiagonalRiseThatTakesAJumpIsNotTakenPastABlockBesideItAtJumpHeight() {
        BlockWorld world = new BlockWorld().floor(-1, -1, 2, 2).block(1, 0, 1, 1.75).solid(1, 3, 0);
        assertEquals(Optional.empty(), Steps.next(world, HERE, 1, 1));
    }

    @Test
    void aDiagonalRiseThatTakesAJumpIsTakenWithBothSidesOpenAtJumpHeight() {
        BlockWorld world = new BlockWorld().floor(-1, -1, 2, 2).block(1, 0, 1, 1.75);
        assertEquals(Optional.of(new Cell(1, 1, 1)), Steps.next(world, HERE, 1, 1));
    }

    @Test
    void aDiagonalRiseOfAStepIsNotAskedAboutJumpHeight() {
        BlockWorld world = new BlockWorld().floor(-1, -1, 2, 2).block(1, 0, 1, 1.5).solid(1, 3, 0);
        assertEquals(Optional.of(new Cell(1, 1, 1)), Steps.next(world, HERE, 1, 1));
    }

    @Test
    void aBodyHalfWayUpAJumpIsTakenToBeOnItsFloor() {
        BlockWorld world = new BlockWorld().floor(-1, -1, 2, 1).solid(1, 1, 0);
        assertEquals(2.0, Steps.floorOf(world, new Cell(1, 2, 0)));
        assertEquals(2.0, Steps.floorOf(world, new Cell(0, 2, 0)));
    }

    /**
     * A look back along the steps asks only the heights a step can come from: from {@link Steps#SAFE_DROP} above where it
     * lands to {@link Steps#HIGHEST_CLIMB} below. Every step from every cell of 10 worlds, one it can't stand in too.
     */
    @Test
    void noStepLandsHigherOrLowerThanTheStatedMost() {
        Random random = new Random(458);
        for (int i = 0; i < 10; i++) {
            BlockWorld world = HillWorlds.next(random);
            for (int x = 0; x < HillWorlds.SIDE; x++) {
                for (int z = 0; z < HillWorlds.SIDE; z++) {
                    for (int y = HillWorlds.LOWEST; y <= HillWorlds.HIGHEST; y++) {
                        assertStepsLandWithinTheStatedMost(world, new Cell(x, y, z));
                    }
                }
            }
        }
    }

    private static void assertStepsLandWithinTheStatedMost(Terrain world, Cell from) {
        for (int[] direction : Steps.DIRECTIONS) {
            Steps.next(world, from, direction[0], direction[1]).ifPresent(to -> {
                int up = to.y() - from.y();
                assertTrue(up >= -Steps.SAFE_DROP && up <= Steps.HIGHEST_CLIMB, from + " to " + to);
                assertEquals(from.offset(direction[0], up, direction[1]), to);
            });
        }
    }
}
