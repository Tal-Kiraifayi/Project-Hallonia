package dev.hallonia.spike.core;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * Expectations from docs/doors-and-gates-design.md, D3 "Closing" and "Whose door it is", D4 and section 5's table. The
 * door is in the cell (10, 64, 10), its middle at x 10.5; the first companion came from the west, cell (9, 64, 10).
 */
class OpenedDoorsTest {
    private static final String WORLD = "world";
    private static final Cell WEST = new Cell(9, 64, 10);
    private static final Cell DOOR_CELL = new Cell(10, 64, 10);
    private static final Cell EAST = new Cell(11, 64, 10);
    private static final Doors.Place DOOR = new Doors.Place(WORLD, DOOR_CELL);

    private static final UUID FIRST = new UUID(0, 1);
    private static final UUID SECOND = new UUID(0, 2);
    private static final UUID FAR = new UUID(0, 3);
    private static final UUID OWNER = new UUID(1, 1);
    private static final UUID OTHER_OWNER = new UUID(1, 2);

    private FakeDoors doors;
    private OpenedDoors opened;

    @BeforeEach
    void setUp() {
        doors = new FakeDoors();
        doors.openDoor(DOOR);
        opened = new OpenedDoors(doors);
        opened.opened(DOOR, WEST, "open");
    }

    private void tick(int times, OpenedDoors.Companion... companions) {
        for (int i = 0; i < times; i++) {
            opened.tick(List.of(companions));
        }
    }

    private static OpenedDoors.Companion companion(Position at, Cell from, Cell to, Cell... ahead) {
        return companion(FIRST, at, from, to, ahead);
    }

    private static OpenedDoors.Companion companion(UUID id, Position at, Cell from, Cell to, Cell... ahead) {
        return new OpenedDoors.Companion(id, at, from, Optional.ofNullable(to), List.of(ahead));
    }

    /** The second companion walks through from the east to the west, one cell a tick. */
    private void theSecondGoesThroughFromTheEast() {
        tick(1, companion(SECOND, at(11.5, 10.5), EAST, DOOR_CELL));
        tick(1, companion(SECOND, at(10.5, 10.5), DOOR_CELL, WEST));
        tick(1, companion(SECOND, at(9.5, 10.5), WEST, null));
    }

    private static Position at(double x, double z) {
        return new Position(WORLD, x, 64, z);
    }

    // Rule: closed after 10 ticks in which nobody wanted it, not after 9.
    // Catches: a count that is off by one either way.
    @Test
    void closedAfterTenTicksNotNine() {
        tick(9);
        assertEquals(List.of(), doors.closes);
        tick(1);
        assertEquals(List.of(DOOR), doors.closes);
        assertEquals("closed", doors.data.get(DOOR));
    }

    // Rule: the count starts over when somebody wants it.
    // Catches: a copy that keeps the count while it is wanted, or counts the ticks in all.
    @Test
    void theCountStartsOverWhenWanted() {
        tick(9);
        tick(1, companion(at(9.5, 10.5), WEST, DOOR_CELL));
        tick(9);
        assertEquals(List.of(), doors.closes);
        tick(1);
        assertEquals(List.of(DOOR), doors.closes);
    }

    // Rule: once closed it leaves the list: nothing more is done to it.
    // Catches: a copy that closes the same door every tick after.
    @Test
    void closedOnlyOnce() {
        tick(25);
        assertEquals(1, doors.closes.size());
    }

    // Rule: wanted by a companion with it in From, with the middle of the body far off.
    // Catches: a copy that looks only at To.
    @Test
    void wantedByACompanionInFrom() {
        tick(30, companion(at(10.5, 10.5), DOOR_CELL, EAST));
        assertEquals(List.of(), doors.closes);
    }

    // Rule: wanted by a companion with it in To.
    // Catches: a copy that looks only at From.
    @Test
    void wantedByACompanionInTo() {
        tick(30, companion(at(9.5, 10.5), WEST, DOOR_CELL));
        assertEquals(List.of(), doors.closes);
    }

    // Rule: a gate on a dirt path is in the cell above the feet of who walks through it: wanted in From, in To and
    // ahead, and gone through, which sets the side.
    // Catches: a copy that compares the cells alone, and shuts the gate in front of the companion.
    @Test
    void aGateOnALowFloorIsWantedAndGoneThroughFromTheCellBelow() {
        Cell under = DOOR_CELL.below();
        tick(30, companion(at(9.5, 10.5), WEST, under));
        tick(30, companion(at(10.5, 10.5), under, EAST));
        tick(30, companion(at(9.0, 10.5), new Cell(7, 64, 10), WEST, under));
        assertEquals(List.of(), doors.closes);

        tick(1, companion(SECOND, at(11.5, 10.5), EAST, under));
        tick(1, companion(SECOND, new Position(WORLD, 10.5, 63.9375, 10.5), under, WEST));
        tick(1, companion(SECOND, at(9.5, 10.5), WEST, null));
        doors.players.add(at(9.0, 10.5)); // Not the side it came from, so not held.
        tick(10);
        assertEquals(List.of(DOOR), doors.closes);
    }

    // Rule: wanted by a companion on a route with the door further on, within 2 blocks: 1.5 yes, 2.5 no.
    // Catches: a copy with no distance, or one that reads 2 as 1 or 3.
    @Test
    void wantedWhenFurtherOnTheRouteWithinTwoBlocks() {
        Cell wayOff = new Cell(7, 64, 10);
        tick(30, companion(at(9.0, 10.5), wayOff, WEST, DOOR_CELL));
        assertEquals(List.of(), doors.closes);
        tick(10, companion(at(7.9, 10.5), wayOff, WEST, DOOR_CELL));
        assertEquals(List.of(DOOR), doors.closes);
    }

    // Rule: a companion beside it with no way through it does not want it.
    // Catches: a copy that counts any companion near.
    @Test
    void notWantedByACompanionBesideItWithNoWayThroughIt() {
        Cell beside = new Cell(10, 64, 11);
        tick(10, companion(at(10.5, 11.5), beside, new Cell(11, 64, 11)));
        assertEquals(List.of(DOOR), doors.closes);
    }

    // Rule: wanted by a player within 2 blocks on the side the companion came from: 1.5 yes, 2.5 no.
    // Catches: a copy with no distance for players.
    @Test
    void wantedByAPlayerOnThatSideWithinTwoBlocks() {
        doors.players.add(at(9.0, 10.5));
        tick(30);
        assertEquals(List.of(), doors.closes);
        doors.players.clear();
        doors.players.add(at(8.0, 10.5));
        tick(10);
        assertEquals(List.of(DOOR), doors.closes);
    }

    // Rule: not wanted by a player on the far side.
    // Catches: a copy that does not tell the sides apart.
    @Test
    void notWantedByAPlayerOnTheFarSide() {
        doors.players.add(at(12.0, 10.5));
        tick(10);
        assertEquals(List.of(DOOR), doors.closes);
    }

    // Rule: a player holds it open and walks away later, with no companion near: closed 10 ticks after.
    // Catches: a copy that closes while the player is still on the side, or never after.
    @Test
    void aPlayerHoldsItUntilTheyLeave() {
        doors.players.add(at(9.0, 10.5));
        tick(20);
        doors.players.clear();
        tick(9);
        assertEquals(List.of(), doors.closes);
        tick(1);
        assertEquals(List.of(DOOR), doors.closes);
    }

    // Rule: the body that opened it is gone and no other companion is there: closed by the same rule.
    // Catches: a copy that keeps a door for the body that opened it.
    @Test
    void closedWhenNoCompanionIsThere() {
        tick(3, companion(at(9.5, 10.5), WEST, DOOR_CELL));
        tick(9);
        assertEquals(List.of(), doors.closes);
        tick(1);
        assertEquals(List.of(DOOR), doors.closes);
    }

    // Rule: each time a companion goes through, the side is set anew: a player on the first side holds it no more.
    // Catches: a copy that keeps the side of the first companion.
    @Test
    void aCompanionWhoGoesThroughSetsTheSideAnew() {
        theSecondGoesThroughFromTheEast();
        doors.players.add(at(9.0, 10.5));
        tick(10);
        assertEquals(List.of(DOOR), doors.closes);
    }

    // Rule: ... and a player behind the second companion holds it.
    // Catches: a copy that sets the side to where the companion went.
    @Test
    void aPlayerBehindTheSecondCompanionHoldsIt() {
        theSecondGoesThroughFromTheEast();
        doors.players.add(at(12.0, 10.5));
        tick(30);
        assertEquals(List.of(), doors.closes);
    }

    // Rule: one who has the door in To and turns back did not go through: the player behind the first still holds it.
    // Catches: a copy that sets the side when a companion only wants the door.
    @Test
    void aCompanionWhoTurnsBackBeforeTheDoorSetsNoSide() {
        doors.players.add(at(9.0, 10.5));
        tick(1, companion(SECOND, at(11.5, 10.5), EAST, DOOR_CELL));
        tick(1, companion(SECOND, at(11.5, 10.5), EAST, new Cell(12, 64, 10)));
        tick(30);
        assertEquals(List.of(), doors.closes);
    }

    // Rule: nor did one who turns back in the doorway.
    // Catches: a copy that sets the side on the way in.
    @Test
    void aCompanionWhoTurnsBackInTheDoorwaySetsNoSide() {
        doors.players.add(at(9.0, 10.5));
        tick(1, companion(SECOND, at(11.5, 10.5), EAST, DOOR_CELL));
        tick(2, companion(SECOND, at(10.5, 10.5), DOOR_CELL, WEST));
        tick(1, companion(SECOND, at(10.5, 10.5), DOOR_CELL, EAST));
        tick(1, companion(SECOND, at(11.5, 10.5), EAST, null));
        tick(30);
        assertEquals(List.of(), doors.closes);
    }

    // Rule: the side is where they came from, also when they turn as they come out, as from a gate standing free.
    // Catches: a copy that takes the side opposite the way out.
    @Test
    void aTurnOnTheWayOutKeepsTheSideTheyCameFrom() {
        Cell north = new Cell(10, 64, 9);
        tick(1, companion(SECOND, at(11.5, 10.5), EAST, DOOR_CELL));
        tick(1, companion(SECOND, at(10.5, 10.5), DOOR_CELL, north));
        tick(1, companion(SECOND, at(10.5, 9.5), north, null));
        doors.players.add(at(12.0, 10.5));
        tick(30);
        assertEquals(List.of(), doors.closes);
    }

    // Rule: one who is put somewhere else from the doorway did not go through.
    // Catches: a copy that sets the side whenever a companion is no longer in the doorway.
    @Test
    void aCompanionPutElsewhereFromTheDoorwaySetsNoSide() {
        doors.players.add(at(9.0, 10.5));
        tick(1, companion(SECOND, at(11.5, 10.5), EAST, DOOR_CELL));
        tick(1, companion(SECOND, at(10.5, 10.5), DOOR_CELL, WEST));
        tick(1, companion(SECOND, at(40.5, 40.5), new Cell(40, 64, 40), null));
        tick(30);
        assertEquals(List.of(), doors.closes);
    }

    // Rule: ... also when that place is over or under the cell beside the door.
    // Catches: a copy that does not look at the height.
    @Test
    void aCompanionPutAboveOrBelowTheOtherSideSetsNoSide() {
        doors.players.add(at(9.0, 10.5));
        for (int height : List.of(84, 66, 62)) {
            tick(1, companion(SECOND, at(11.5, 10.5), EAST, DOOR_CELL));
            tick(1, companion(SECOND, at(10.5, 10.5), DOOR_CELL, WEST));
            tick(1, companion(SECOND, new Position(WORLD, 9.5, height, 10.5), new Cell(9, height, 10), null));
        }
        tick(30);
        assertEquals(List.of(), doors.closes);
    }

    // Rule: a step up on the way out, jumped from the doorway, is a way through.
    // Catches: a copy that takes only the door's own height.
    @Test
    void aStepUpOnTheWayOutIsAWayThrough() {
        Cell up = new Cell(9, 65, 10);
        tick(1, companion(SECOND, at(11.5, 10.5), EAST, DOOR_CELL));
        tick(1, companion(SECOND, at(10.5, 10.5), DOOR_CELL, up));
        tick(1, companion(SECOND, new Position(WORLD, 10.2, 65.1, 10.5), DOOR_CELL, up));
        tick(1, companion(SECOND, new Position(WORLD, 9.9, 65.2, 10.5), DOOR_CELL, up));
        tick(1, companion(SECOND, new Position(WORLD, 9.5, 65, 10.5), up, null));
        doors.players.add(at(9.0, 10.5));
        tick(10);
        assertEquals(List.of(DOOR), doors.closes);
    }

    // Rule: the side is set by where the body goes, not by From and To: the route is given up in the doorway.
    // Catches: a copy that reads the way through from the steps of a route.
    @Test
    void aRouteGivenUpInTheDoorwayStillSetsTheSideOfOneWhoGoesOn() {
        tick(1, companion(SECOND, at(11.5, 10.5), EAST, DOOR_CELL));
        tick(1, companion(SECOND, at(10.9, 10.5), EAST, DOOR_CELL));
        tick(1, companion(SECOND, at(10.5, 10.5), EAST, null));
        tick(1, companion(SECOND, at(9.9, 10.5), EAST, null));
        doors.players.add(at(9.0, 10.5));
        tick(10);
        assertEquals(List.of(DOOR), doors.closes);
    }

    // Rule: down into the doorway from above is from no side, and up out of it is to no side.
    // Catches: a copy that takes the cell above the doorway for a side: then no player could hold the door.
    @Test
    void fromAboveOrToAboveIsNoSide() {
        doors.players.add(at(9.0, 10.5));
        for (double height : List.of(66.0, 65.0, 64.0)) {
            tick(1, companion(SECOND, new Position(WORLD, 10.5, height, 10.5), DOOR_CELL, WEST));
        }
        tick(1, companion(SECOND, at(9.5, 10.5), WEST, null));
        tick(1, companion(SECOND, at(20.5, 10.5), new Cell(20, 64, 10), null));
        tick(1, companion(SECOND, at(11.5, 10.5), EAST, DOOR_CELL));
        for (double height : List.of(64.0, 65.0, 66.0)) {
            tick(1, companion(SECOND, new Position(WORLD, 10.5, height, 10.5), DOOR_CELL, WEST));
        }
        tick(30);
        assertEquals(List.of(), doors.closes);
    }

    // Rule: who is first seen in the doorway sets no side.
    // Catches: a copy that takes the side opposite the way out for theirs.
    @Test
    void oneFirstSeenInTheDoorwaySetsNoSide() {
        doors.players.add(at(9.0, 10.5));
        tick(1, companion(SECOND, at(10.5, 10.5), DOOR_CELL, WEST));
        tick(1, companion(SECOND, at(9.5, 10.5), WEST, null));
        tick(30);
        assertEquals(List.of(), doors.closes);
    }

    // Rule: what was seen before the chunk was unloaded is no proof of a way through after it.
    // Catches: a copy that remembers across the gap who was in the doorway.
    @Test
    void oneSeenInTheDoorwayBeforeAnUnloadDidNotGoThrough() {
        doors.players.add(at(9.0, 10.5));
        tick(1, companion(SECOND, at(11.5, 10.5), EAST, DOOR_CELL));
        tick(1, companion(SECOND, at(10.5, 10.5), DOOR_CELL, WEST));
        doors.data.remove(DOOR);
        tick(3);
        doors.openDoor(DOOR);
        tick(1, companion(SECOND, at(9.5, 10.5), WEST, null));
        tick(30);
        assertEquals(List.of(), doors.closes);
    }

    // Rule: two companions at once, more than 3 blocks apart: held for the second, and closed 10 ticks after them.
    // Catches: a copy that looks at one companion only, or closes behind the first.
    @Test
    void theFirstIsFarOnAndTheSecondStillComes() {
        OpenedDoors.Companion farOn = companion(at(13.5, 10.5), new Cell(13, 64, 10), new Cell(14, 64, 10));
        tick(20, farOn, companion(SECOND, at(9.0, 10.5), new Cell(8, 64, 10), WEST, DOOR_CELL));
        tick(3, farOn, companion(SECOND, at(9.5, 10.5), WEST, DOOR_CELL));
        tick(3, farOn, companion(SECOND, at(10.5, 10.5), DOOR_CELL, EAST));
        tick(9, farOn, companion(SECOND, at(11.5, 10.5), EAST, null));
        assertEquals(List.of(), doors.closes);
        tick(1, farOn, companion(SECOND, at(11.5, 10.5), EAST, null));
        assertEquals(List.of(DOOR), doors.closes);
    }

    // Rule: within 2 blocks: exactly 2 is near, a little more is not. Measured to the middle of the door's floor.
    // Catches: a copy that leaves out exactly 2, or measures to the middle of the door's height.
    @Test
    void exactlyTwoBlocksIsNear() {
        doors.players.add(at(8.5, 10.5));
        tick(30);
        assertEquals(List.of(), doors.closes);
        doors.players.clear();
        doors.players.add(at(8.49, 10.5));
        tick(10);
        assertEquals(List.of(DOOR), doors.closes);
    }

    // Rule: two companions in a row, more than 3 blocks apart: closed after the second; the second turns back before
    // the door and it is closed all the same.
    // Catches: a copy that waits for a companion that never comes through, or closes between the two.
    @Test
    void twoCompanionsInARow() {
        tick(3, companion(at(9.5, 10.5), WEST, DOOR_CELL));
        tick(8);
        assertEquals(List.of(), doors.closes);
        Cell wayOff = new Cell(7, 64, 10);
        tick(2, companion(at(9.0, 10.5), wayOff, WEST, DOOR_CELL));
        tick(9, companion(at(5.5, 10.5), wayOff, WEST));
        assertEquals(List.of(), doors.closes);
        tick(1, companion(at(5.5, 10.5), wayOff, WEST));
        assertEquals(List.of(DOOR), doors.closes);
    }

    // Rule: not closed while something alive is in the space: it stays, and closes 10 ticks after it is free.
    // Catches: a copy that closes on a body, closes the tick it is free, or looks only every 10 ticks.
    @Test
    void notClosedWhileTheSpaceIsTaken() {
        doors.space.put(DOOR, Doors.Space.TAKEN);
        tick(13);
        assertEquals(List.of(), doors.closes);
        doors.space.put(DOOR, Doors.Space.FREE);
        tick(9);
        assertEquals(List.of(), doors.closes);
        tick(1);
        assertEquals(List.of(DOOR), doors.closes);
    }

    // Rule: a space that is not known counts as wanted, also in the tick in which the door would close.
    // Catches: a copy that reads unknown as free, or that asks once and then only counts on.
    @Test
    void notClosedWhileTheSpaceIsNotKnown() {
        tick(9);
        doors.space.put(DOOR, Doors.Space.UNKNOWN);
        tick(1);
        assertEquals(List.of(), doors.closes);
        doors.space.put(DOOR, Doors.Space.FREE);
        tick(9);
        assertEquals(List.of(), doors.closes);
        tick(1);
        assertEquals(List.of(DOOR), doors.closes);
    }

    // Rule: when its chunk is back its space is asked before it is closed.
    // Catches: a copy that closes it on its return because the ten ticks are over.
    @Test
    void onItsReturnItIsNotClosedOnABody() {
        doors.data.remove(DOOR);
        tick(15);
        doors.openDoor(DOOR);
        doors.space.put(DOOR, Doors.Space.TAKEN);
        tick(1);
        assertEquals(List.of(), doors.closes);
        doors.space.put(DOOR, Doors.Space.FREE);
        tick(9);
        assertEquals(List.of(), doors.closes);
        tick(1);
        assertEquals(List.of(DOOR), doors.closes);
    }

    // Rule: the plugin stops: an unchanged free door is closed at once, without the 10 ticks.
    // Catches: a copy that waits, or that leaves the doors open.
    @Test
    void stopClosesAtOnce() {
        tick(1);
        opened.stop();
        assertEquals(List.of(DOOR), doors.closes);
    }

    // Rule: on a stop a door changed since the last tick stays as it is.
    // Catches: a copy that closes without comparing.
    @Test
    void stopLeavesAChangedDoor() {
        doors.data.put(DOOR, "open, powered");
        opened.stop();
        assertEquals(List.of(), doors.closes);
    }

    // Rule: on a stop a door whose space is not free, or not known, stays open.
    // Catches: a copy that closes on a body when it stops.
    @Test
    void stopLeavesADoorWithSomethingInIt() {
        doors.space.put(DOOR, Doors.Space.TAKEN);
        opened.stop();
        opened.opened(DOOR, WEST, "open");
        doors.space.put(DOOR, Doors.Space.UNKNOWN);
        opened.stop();
        assertEquals(List.of(), doors.closes);
    }

    // Rule: on a stop a door in a chunk that is not loaded stays open.
    // Catches: a copy that closes a door it cannot see.
    @Test
    void stopLeavesADoorInAChunkNotLoaded() {
        doors.data.remove(DOOR);
        opened.stop();
        assertEquals(List.of(), doors.closes);
    }

    // Rule: after a stop the list is empty: nothing is closed later.
    // Catches: a copy that keeps the list.
    @Test
    void afterAStopNothingIsKept() {
        doors.space.put(DOOR, Doors.Space.TAKEN);
        opened.stop();
        doors.space.put(DOOR, Doors.Space.FREE);
        tick(30);
        assertEquals(List.of(), doors.closes);
    }

    // Rule: shut by somebody, then opened again: the door left the list in between, and is not closed for them.
    // Catches: a copy that compares only at the moment of closing.
    @Test
    void shutAndOpenedAgainBySomebodyIsNotClosed() {
        tick(3);
        doors.closedDoor(DOOR);
        tick(1);
        doors.openDoor(DOOR);
        tick(30);
        assertEquals(List.of(), doors.closes);
    }

    // Rule: replaced by another door, or its redstone power changed: its data differs, and it is not closed.
    // Catches: a copy that compares only whether it is open.
    @Test
    void aReplacedOrPoweredDoorIsNotClosed() {
        doors.data.put(DOOR, "open, other kind");
        tick(30);
        assertEquals(List.of(), doors.closes);
        doors.data.put(DOOR, "open");
        tick(30);
        assertEquals(List.of(), doors.closes);
    }

    // Rule: gone is forgotten.
    // Catches: a copy that closes a place where no door stands.
    @Test
    void aDoorThatIsGoneIsForgotten() {
        doors.data.put(DOOR, "air");
        tick(30);
        assertEquals(List.of(), doors.closes);
    }

    // Rule: the same place in two worlds is two doors.
    // Catches: a copy that keys the list by cell alone.
    @Test
    void theSamePlaceInTwoWorldsIsTwoDoors() {
        Doors.Place nether = new Doors.Place("nether", DOOR_CELL);
        doors.openDoor(nether);
        opened.opened(nether, WEST, "open");
        doors.data.put(DOOR, "open, powered");
        tick(10);
        assertEquals(List.of(nether), doors.closes);
    }

    // Rule: a companion in another world holds no door here, though its cells are the same.
    // Catches: a copy that compares cells without the world.
    @Test
    void aCompanionInAnotherWorldHoldsNothing() {
        Position other = new Position("nether", 9.5, 64, 10.5);
        tick(10, companion(other, WEST, DOOR_CELL));
        assertEquals(List.of(DOOR), doors.closes);
    }

    // Rule: a door in a chunk that is not loaded is kept, nothing is done, and it is closed once the chunk is there.
    // Catches: a copy that forgets it, or closes at once on loading before the count is full.
    @Test
    void aDoorInAChunkNotLoadedIsKeptAndClosedWhenItLoads() {
        doors.data.remove(DOOR);
        tick(15);
        assertEquals(List.of(), doors.closes);
        doors.openDoor(DOOR);
        tick(1);
        assertEquals(List.of(DOOR), doors.closes);
    }

    // Rule: ... but not before ten ticks have passed in all.
    // Catches: a copy that closes the first time the chunk is there.
    @Test
    void aShortTimeNotLoadedDoesNotCloseIt() {
        doors.data.remove(DOOR);
        tick(3);
        doors.openDoor(DOOR);
        tick(6);
        assertEquals(List.of(), doors.closes);
        tick(1);
        assertEquals(List.of(DOOR), doors.closes);
    }

    // Rule: a door found open, opened by no companion, was never handed over: stays open.
    // Catches: a copy that closes any open door.
    @Test
    void aDoorNobodyOpenedStaysOpen() {
        Doors.Place found = new Doors.Place(WORLD, new Cell(50, 64, 50));
        doors.openDoor(found);
        tick(40);
        assertEquals(List.of(DOOR), doors.closes);
        assertEquals("open", doors.data.get(found));
    }

    private void theOwnerLeftItOpen() {
        opened = new OpenedDoors(doors);
        opened.leftOpenByTheOwner(DOOR, OWNER, WEST, "open");
    }

    private static OpenedDoors.Companion follower(UUID id, UUID owner, Position at, Cell from, Cell to) {
        return new OpenedDoors.Companion(id, at, from, Optional.ofNullable(to), List.of(), Optional.ofNullable(owner));
    }

    /** A companion of the owner far from the door: it keeps the wait alive and does nothing else. */
    private static OpenedDoors.Companion farFollower() {
        return follower(FAR, OWNER, new Position(WORLD, 0.5, 64, 0.5), new Cell(0, 64, 0), null);
    }

    /** A companion walks through from the west to the east, one cell a tick, the three ticks that it takes. */
    private void walksThrough(UUID id, UUID following, OpenedDoors.Companion... others) {
        tick(1, with(follower(id, following, at(9.5, 10.5), WEST, DOOR_CELL), others));
        tick(1, with(follower(id, following, at(10.5, 10.5), DOOR_CELL, EAST), others));
        tick(1, with(follower(id, following, at(11.5, 10.5), EAST, null), others));
    }

    private static OpenedDoors.Companion[] with(OpenedDoors.Companion one, OpenedDoors.Companion... others) {
        OpenedDoors.Companion[] all = new OpenedDoors.Companion[others.length + 1];
        all[0] = one;
        System.arraycopy(others, 0, all, 1, others.length);
        return all;
    }

    // Rule (owner, 2026-12-26): a door the owner left open is kept until a companion has gone through it.
    // Catches: a copy that closes it in front of a companion who is still on the way.
    @Test
    void ownerDoorStaysOpenUntilACompanionHasGoneThrough() {
        theOwnerLeftItOpen();
        tick(30, farFollower());
        assertEquals(List.of(), doors.closes);
    }

    // Rule: after a true exit, 9 free ticks leave it open and the 10th closes it.
    // Catches: a count off by one, or one that starts before the exit.
    @Test
    void closedBehindTheCompanionAfterTenFreeTicksNotNine() {
        theOwnerLeftItOpen();
        walksThrough(FIRST, OWNER);
        tick(9);
        assertEquals(List.of(), doors.closes);
        tick(1);
        assertEquals(List.of(DOOR), doors.closes);
        assertEquals("closed", doors.data.get(DOOR));
    }

    // Rule: a companion that comes up to the door and goes back has not gone through: nothing starts.
    // Catches: a copy that arms on To or on a cell in the doorway.
    @Test
    void approachAndRetreatDoNotArm() {
        theOwnerLeftItOpen();
        tick(1, follower(FIRST, OWNER, at(9.5, 10.5), WEST, DOOR_CELL));
        tick(1, follower(FIRST, OWNER, at(8.5, 10.5), new Cell(8, 64, 10), WEST));
        tick(30, farFollower());
        assertEquals(List.of(), doors.closes);
    }

    // Rule: one who turns back inside the doorway has not gone through.
    // Catches: a copy that arms on being in the doorway.
    @Test
    void turningBackInsideTheDoorwayDoesNotArm() {
        theOwnerLeftItOpen();
        tick(1, follower(FIRST, OWNER, at(9.5, 10.5), WEST, DOOR_CELL));
        tick(1, follower(FIRST, OWNER, at(10.5, 10.5), DOOR_CELL, EAST));
        tick(1, follower(FIRST, OWNER, at(9.5, 10.5), WEST, DOOR_CELL));
        tick(1, follower(FIRST, OWNER, at(8.5, 10.5), new Cell(8, 64, 10), WEST));
        tick(30, farFollower());
        assertEquals(List.of(), doors.closes);
    }

    // Rule: a companion that does not follow this owner arms nothing, whoever it belongs to.
    // Catches: a copy that lets another player's companion close it.
    @Test
    void anotherPlayersCompanionCrossingLeavesItOpen() {
        theOwnerLeftItOpen();
        walksThrough(SECOND, OTHER_OWNER, farFollower());
        tick(30, farFollower());
        assertEquals(List.of(), doors.closes);
    }

    // Rule: the owner's own companion on an errand, following nobody, arms nothing.
    // Catches: a copy that counts any companion of the owner.
    @Test
    void theOwnersCompanionOnAnErrandCrossingLeavesItOpen() {
        theOwnerLeftItOpen();
        walksThrough(SECOND, null, farFollower());
        tick(30, farFollower());
        assertEquals(List.of(), doors.closes);
    }

    // Rule: an open door that nobody reported is left alone, whoever goes through.
    // Catches: a copy that closes every open door a companion crosses.
    @Test
    void aStrangersOpenDoorIsLeftAlone() {
        opened = new OpenedDoors(doors);
        walksThrough(FIRST, OWNER);
        tick(30);
        assertEquals(List.of(), doors.closes);
    }

    // Rule: a companion in another world does not go through it.
    // Catches: a copy that compares cells without the world.
    @Test
    void aCompanionInAnotherWorldDoesNotGoThroughIt() {
        theOwnerLeftItOpen();
        String nether = "nether";
        for (double x : new double[] {9.5, 10.5, 11.5}) {
            tick(1, follower(SECOND, OWNER, new Position(nether, x, 64, 10.5), new Cell((int) x, 64, 10), null),
                    farFollower());
        }
        tick(30, farFollower());
        assertEquals(List.of(), doors.closes);
    }

    // Rule: a gap of 19 ticks with no follower keeps the wait: a later passage closes the door.
    // Catches: a copy that drops it at the first tick without a follower.
    @Test
    void aGapOfNineteenTicksKeepsTheWait() {
        theOwnerLeftItOpen();
        tick(5, farFollower());
        tick(19);
        walksThrough(FIRST, OWNER);
        tick(10);
        assertEquals(List.of(DOOR), doors.closes);
    }

    // Rule: 20 ticks in a row with no follower drop the wait, the door left open, and it is asked about no more.
    // Catches: a copy that closes it, or keeps asking about it.
    @Test
    void twentyTicksWithoutAFollowerDropTheWaitWithoutClosing() {
        theOwnerLeftItOpen();
        tick(5, farFollower());
        tick(20);
        assertEquals(List.of(), doors.closes);
        doors.dataReads.clear();
        tick(20, farFollower());
        assertEquals(List.of(), doors.dataReads);
        assertEquals("open", doors.data.get(DOOR));
    }

    // Rule: a companion missing from one tick's list in the doorway loses the crossing: the door stays open.
    // Catches: a copy that guesses the crossing from a position it did not see.
    @Test
    void aCompanionLostInTheDoorwayLeavesItOpen() {
        theOwnerLeftItOpen();
        tick(1, follower(FIRST, OWNER, at(9.5, 10.5), WEST, DOOR_CELL), farFollower());
        tick(1, follower(FIRST, OWNER, at(10.5, 10.5), DOOR_CELL, EAST), farFollower());
        tick(1, farFollower());
        tick(1, follower(FIRST, OWNER, at(11.5, 10.5), EAST, null), farFollower());
        tick(30, farFollower());
        assertEquals(List.of(), doors.closes);
    }

    // Rule: a pass after the follow ended arms nothing.
    // Catches: a copy that keeps the entry after the companion is gone.
    @Test
    void aLaterUnrelatedPassDoesNotArmADroppedWait() {
        theOwnerLeftItOpen();
        tick(20);
        walksThrough(FIRST, OWNER);
        tick(30);
        assertEquals(List.of(), doors.closes);
    }

    // Rule: dropping a wait leaves the active entries alone: a door a companion opened still closes after 10 ticks.
    // Catches: a copy that clears the list, or closes the dropped door with it.
    @Test
    void droppingAWaitLeavesActiveEntriesAlone() {
        Doors.Place other = new Doors.Place(WORLD, new Cell(20, 64, 20));
        doors.openDoor(other);
        opened.leftOpenByTheOwner(other, OWNER, WEST, "open");
        tick(20);
        assertEquals(List.of(DOOR), doors.closes);
        assertEquals("open", doors.data.get(other));
    }

    // Rule: the wait ends by itself: at 599 ticks it still waits, at 600 it is forgotten, left open.
    // Catches: a count off by one, or a wait that never ends.
    @Test
    void theWaitEndsAfterSixHundredTicks() {
        theOwnerLeftItOpen();
        tick(596, farFollower());
        walksThrough(FIRST, OWNER);
        tick(10);
        assertEquals(List.of(DOOR), doors.closes);
    }

    // Rule (the PO's reading): following is asked at the exit only; one switched to follow in the doorway counts.
    // Catches: a copy that asks about following on entry too.
    @Test
    void aCompanionSwitchedToFollowInTheDoorwayArmsIt() {
        theOwnerLeftItOpen();
        tick(1, follower(FIRST, null, at(9.5, 10.5), WEST, DOOR_CELL), farFollower());
        tick(1, follower(FIRST, null, at(10.5, 10.5), DOOR_CELL, EAST), farFollower());
        tick(1, follower(FIRST, OWNER, at(11.5, 10.5), EAST, null), farFollower());
        tick(10, farFollower());
        assertEquals(List.of(DOOR), doors.closes);
    }

    // Rule: the 600th tick still counts a crossing that ends on it; one that ends on the 601st is too late.
    // Catches: an expiry that is looked at before the tick's crossing, or one a tick late.
    @Test
    void aCrossingEndingOnTheSixHundredthTickStillCounts() {
        theOwnerLeftItOpen();
        tick(597, farFollower());
        walksThrough(FIRST, OWNER, farFollower());
        tick(10, farFollower());
        assertEquals(List.of(DOOR), doors.closes);
    }

    @Test
    void aCrossingEndingOnTheSixHundredAndFirstTickIsTooLate() {
        theOwnerLeftItOpen();
        tick(598, farFollower());
        walksThrough(FIRST, OWNER, farFollower());
        tick(30, farFollower());
        assertEquals(List.of(), doors.closes);
        assertEquals("open", doors.data.get(DOOR));
    }

    @Test
    void aPassAfterTheWaitClosesNothing() {
        theOwnerLeftItOpen();
        tick(600, farFollower());
        doors.dataReads.clear();
        tick(5, farFollower());
        assertEquals(List.of(), doors.dataReads);
        walksThrough(FIRST, OWNER);
        tick(30);
        assertEquals(List.of(), doors.closes);
        assertEquals("open", doors.data.get(DOOR));
    }

    // Rule: shut by somebody while it waits, it leaves the list: opened again, it is theirs.
    // Catches: a copy that keeps a waiting door whose data changed.
    @Test
    void aWaitingDoorChangedByOthersIsForgotten() {
        theOwnerLeftItOpen();
        doors.closedDoor(DOOR);
        tick(1, farFollower());
        doors.openDoor(DOOR);
        walksThrough(FIRST, OWNER);
        tick(30);
        assertEquals(List.of(), doors.closes);
    }

    // Rule: on a stop a door no companion has gone through is left as it is.
    // Catches: a copy that closes the owner's door when the plugin stops.
    @Test
    void stopLeavesAWaitingDoor() {
        theOwnerLeftItOpen();
        tick(1, farFollower());
        opened.stop();
        assertEquals(List.of(), doors.closes);
    }

    // Rule: one the companion opened is not made to wait by a later report of the same door as it stands.
    // Catches: a copy that replaces the entry and so never closes a door a companion has opened.
    @Test
    void aDoorACompanionOpenedIsNotMadeToWait() {
        opened.leftOpenByTheOwner(DOOR, OWNER, WEST, "open");
        tick(10);
        assertEquals(List.of(DOOR), doors.closes);
    }

    // Rule: one report for each leaf of a double door; the leaf gone through is closed, the other is not.
    // Catches: a copy that treats the two leaves as one door.
    @Test
    void eachLeafIsItsOwnDoor() {
        Doors.Place other = new Doors.Place(WORLD, new Cell(10, 64, 11));
        doors.openDoor(other);
        theOwnerLeftItOpen();
        opened.leftOpenByTheOwner(other, OWNER, WEST, "open");
        walksThrough(FIRST, OWNER, farFollower());
        tick(10, farFollower());
        assertEquals(List.of(DOOR), doors.closes);
        for (double x : new double[] {9.5, 10.5, 11.5}) {
            tick(1, follower(FIRST, OWNER, at(x, 11.5), new Cell((int) x, 64, 11), null), farFollower());
        }
        tick(10);
        assertEquals(List.of(DOOR, other), doors.closes);
    }

    // Rule: a report for a door whose data changed replaces the entry, and it waits anew.
    // Catches: a copy that keeps the old entry, which is then dropped for its stale data.
    @Test
    void aReportWithNewDataReplacesTheEntry() {
        theOwnerLeftItOpen();
        doors.data.put(DOOR, "open, turned");
        opened.leftOpenByTheOwner(DOOR, OWNER, WEST, "open, turned");
        walksThrough(FIRST, OWNER);
        tick(10);
        assertEquals(List.of(DOOR), doors.closes);
    }
}
