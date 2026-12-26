package dev.hallonia.spike.core;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.List;
import java.util.Optional;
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
        return new OpenedDoors.Companion(at, from, Optional.ofNullable(to), List.of(ahead));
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

    // Rule: the side is set anew by each companion that goes through: a player behind the one that came back holds it,
    // one on the first side does not.
    // Catches: a copy that keeps the side of the first companion.
    @Test
    void theSideIsSetAnewByTheNextCompanion() {
        tick(1, companion(at(10.5, 10.5), EAST, DOOR_CELL));
        doors.players.add(at(9.0, 10.5));
        tick(10);
        assertEquals(List.of(DOOR), doors.closes);
    }

    // Rule: ... and a player on the new side holds it.
    // Catches: a copy that sets the side wrong, or not at all.
    @Test
    void aPlayerBehindTheSecondCompanionHoldsIt() {
        tick(1, companion(at(10.5, 10.5), EAST, DOOR_CELL));
        doors.players.add(at(12.0, 10.5));
        tick(30);
        assertEquals(List.of(), doors.closes);
    }

    // Rule: the side is the one opposite To when the companion has the door in From.
    // Catches: a copy that sets the side to To.
    @Test
    void theSideCountsFromTheDoorToo() {
        tick(1, companion(at(10.5, 10.5), DOOR_CELL, WEST));
        doors.players.add(at(12.0, 10.5));
        tick(30);
        assertEquals(List.of(), doors.closes);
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
    // Catches: a copy that closes on a body, one that closes the tick it is free, or one that looks only every 10 ticks.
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

    // Rule: a space that is not known counts as wanted.
    // Catches: a copy that reads unknown as free.
    @Test
    void notClosedWhileTheSpaceIsNotKnown() {
        doors.space.put(DOOR, Doors.Space.UNKNOWN);
        tick(40);
        assertEquals(List.of(), doors.closes);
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
}
