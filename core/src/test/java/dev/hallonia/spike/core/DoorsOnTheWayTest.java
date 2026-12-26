package dev.hallonia.spike.core;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * Expectations from docs/doors-and-gates-design.md, D3 "Opening" and "A refusal", and section 5's table. The door is
 * in the cell (10, 64, 10); the body walks along x.
 */
class DoorsOnTheWayTest {
    private static final String WORLD = "world";
    private static final Cell WEST = new Cell(9, 64, 10);
    private static final Cell DOOR_CELL = new Cell(10, 64, 10);
    private static final Cell EAST = new Cell(11, 64, 10);
    private static final Doors.Place DOOR = new Doors.Place(WORLD, DOOR_CELL);
    private static final Step INTO_DOOR = new Step(WEST, DOOR_CELL);
    private static final Step OUT_OF_DOOR = new Step(DOOR_CELL, EAST);
    private static final Step BACK_INTO_DOOR = new Step(EAST, DOOR_CELL);

    private FakeDoors doors;
    private OpenedDoors opened;
    private DoorsOnTheWay way;

    @BeforeEach
    void setUp() {
        doors = new FakeDoors();
        doors.closedDoor(DOOR);
        opened = new OpenedDoors(doors);
        way = new DoorsOnTheWay(doors, opened);
    }

    // Rule: on a route a closed door in To is opened, and told the side the body came from.
    // Catches: a copy that looks only at From, or that gives the wrong side.
    @Test
    void aClosedDoorInToIsOpened() {
        assertFalse(way.onRoute(WORLD, INTO_DOOR, 0));
        assertEquals(List.of(DOOR), doors.openTries);
        assertEquals("open", doors.data.get(DOOR));
        assertEquals(WEST, doors.lastCameFrom);
    }

    // Rule: a closed door in From is opened; the side it came from is the one opposite To.
    // Catches: a copy that looks only at To, or that takes To as the side.
    @Test
    void aClosedDoorInFromIsOpened() {
        assertFalse(way.onRoute(WORLD, OUT_OF_DOOR, 0));
        assertEquals(List.of(DOOR), doors.openTries);
        assertEquals(WEST, doors.lastCameFrom);
    }

    // Rule: a door that is already open is not opened.
    // Catches: a copy that opens whatever stands in From or To.
    @Test
    void anOpenDoorIsNotOpened() {
        doors.openDoor(DOOR);
        assertFalse(way.onRoute(WORLD, INTO_DOOR, 0));
        assertEquals(List.of(), doors.openTries);
    }

    // Rule: only a door in From or To of the present step is opened, not one further along.
    // Catches: a copy that opens every closed door near the route.
    @Test
    void aDoorBeyondTheStepIsNotOpened() {
        assertFalse(way.onRoute(WORLD, new Step(new Cell(8, 64, 10), WEST), 0));
        assertEquals(List.of(), doors.openTries);
    }

    // Rule: walking straight or standing still, nothing is opened.
    // Catches: a copy that opens a door when it is not on a route.
    @Test
    void notOnARouteOpensNothing() {
        way.notOnRoute();
        assertEquals(List.of(), doors.openTries);
    }

    // Rule: a door found open, opened by no companion, stays open: nothing is handed to the list that closes doors.
    // Catches: a copy that hands every door it meets to OpenedDoors.
    @Test
    void aDoorFoundOpenIsNeverClosed() {
        doors.openDoor(DOOR);
        way.onRoute(WORLD, INTO_DOOR, 0);
        for (int tick = 0; tick < 30; tick++) {
            opened.tick(List.of());
        }
        assertEquals(List.of(), doors.closes);
    }

    // Rule: a door the body opened goes into the list of opened doors, and is closed 10 ticks after, not 9.
    // Catches: a copy that opens but does not hand the door over.
    @Test
    void aDoorItOpenedIsHandedToTheList() {
        way.onRoute(WORLD, INTO_DOOR, 0);
        for (int tick = 0; tick < 9; tick++) {
            opened.tick(List.of());
        }
        assertEquals(List.of(), doors.closes);
        opened.tick(List.of());
        assertEquals(List.of(DOOR), doors.closes);
    }

    // Rule: every door that a companion opened is kept, with its data as it was just after the opening.
    // Catches: a copy that asks for the data afterwards, and loses the door if its chunk is unloaded by then.
    @Test
    void aDoorUnloadedRightAfterItWasOpenedIsClosedOnItsReturn() {
        doors.unloadsAfterOpening = true;
        assertFalse(way.onRoute(WORLD, INTO_DOOR, 0));
        opened.tick(List.of());
        doors.openDoor(DOOR);
        for (int tick = 0; tick < 9; tick++) {
            opened.tick(List.of());
        }
        assertEquals(List.of(DOOR), doors.closes);
    }

    // Rule: a refusal gives up the route, and the door is read as it stands.
    // Catches: a copy that goes on with the route, or does not name the door.
    @Test
    void aForbiddenOpeningGivesUpTheRouteAndNamesTheDoor() {
        doors.forbidden.add(DOOR);
        assertTrue(way.onRoute(WORLD, INTO_DOOR, 1_000));
        assertEquals(Set.of(DOOR), way.readAsTheyStand(WORLD, 1_000));
        assertEquals("closed", doors.data.get(DOOR));
    }

    // Rule: a refused door is not tried again for 200 ticks: not from another side, not on another step. At 200 it is.
    // Catches: a copy that forgets at 199 or keeps to 201; one that remembers by step instead of by door.
    @Test
    void aRefusedDoorIsNotTriedAgainForTwoHundredTicks() {
        doors.forbidden.add(DOOR);
        way.onRoute(WORLD, INTO_DOOR, 1_000);
        assertTrue(way.onRoute(WORLD, OUT_OF_DOOR, 1_100));
        assertTrue(way.onRoute(WORLD, BACK_INTO_DOOR, 1_199));
        assertEquals(Set.of(DOOR), way.readAsTheyStand(WORLD, 1_199));
        assertEquals(1, doors.openTries.size());
        assertEquals(Set.of(), way.readAsTheyStand(WORLD, 1_200));
        assertTrue(way.onRoute(WORLD, BACK_INTO_DOOR, 1_200));
        assertEquals(2, doors.openTries.size());
    }

    // Rule: the time runs from the refusal, and each refusal starts it anew.
    // Catches: a copy that does not start over after a second refusal.
    @Test
    void aSecondRefusalStartsTheTimeOver() {
        doors.forbidden.add(DOOR);
        way.onRoute(WORLD, INTO_DOOR, 0);
        way.onRoute(WORLD, INTO_DOOR, 200);
        assertEquals(2, doors.openTries.size());
        way.onRoute(WORLD, INTO_DOOR, 399);
        assertEquals(2, doors.openTries.size());
        way.onRoute(WORLD, INTO_DOOR, 400);
        assertEquals(3, doors.openTries.size());
    }

    // Rule: shut again while the body is still on the step for which it opened it is a refusal, and is not tried again.
    // Catches: a copy that opens it again on the same step, so that a door shut in its face is opened every tick.
    @Test
    void aDoorShutAgainOnTheSameStepIsARefusal() {
        assertFalse(way.onRoute(WORLD, INTO_DOOR, 500));
        doors.closedDoor(DOOR);
        assertTrue(way.onRoute(WORLD, INTO_DOOR, 501));
        assertEquals(1, doors.openTries.size());
        assertEquals(Set.of(DOOR), way.readAsTheyStand(WORLD, 501));
        assertTrue(way.onRoute(WORLD, INTO_DOOR, 699));
        assertEquals(1, doors.openTries.size());
        assertFalse(way.onRoute(WORLD, INTO_DOOR, 701));
        assertEquals(2, doors.openTries.size());
    }

    // Rule: a door that was opened, and closed behind the body, is opened again when it comes back at once: no refusal.
    // Catches: a copy that counts any second opening as a refusal.
    @Test
    void aDoorClosedBehindItIsOpenedAgainOnTheWayBack() {
        way.onRoute(WORLD, INTO_DOOR, 0);
        way.onRoute(WORLD, OUT_OF_DOOR, 1);
        doors.closedDoor(DOOR);
        assertFalse(way.onRoute(WORLD, BACK_INTO_DOOR, 2));
        assertEquals(2, doors.openTries.size());
        assertEquals(Set.of(), way.readAsTheyStand(WORLD, 2));
    }

    // Rule: leaving the route forgets the step; the same step later, a door shut meanwhile, is no refusal.
    // Catches: a copy that keeps the step for ever.
    @Test
    void theStepIsForgottenWhenItLeavesTheRoute() {
        way.onRoute(WORLD, INTO_DOOR, 0);
        way.notOnRoute();
        doors.closedDoor(DOOR);
        assertFalse(way.onRoute(WORLD, INTO_DOOR, 50));
        assertEquals(2, doors.openTries.size());
    }

    // Rule: another body remembers for itself.
    // Catches: a copy that keeps refusals in a place shared by all bodies.
    @Test
    void anotherBodyMayTryTheSameDoor() {
        doors.forbidden.add(DOOR);
        way.onRoute(WORLD, INTO_DOOR, 0);
        DoorsOnTheWay other = new DoorsOnTheWay(doors, opened);
        assertEquals(Set.of(), other.readAsTheyStand(WORLD, 5));
        assertTrue(other.onRoute(WORLD, INTO_DOOR, 10));
        assertEquals(2, doors.openTries.size());
    }

    // Rule: the same place in another world is another door.
    // Catches: a copy that keeps refusals by cell alone.
    @Test
    void theSamePlaceInAnotherWorldIsAnotherDoor() {
        Doors.Place nether = new Doors.Place("nether", DOOR_CELL);
        doors.closedDoor(nether);
        doors.forbidden.add(DOOR);
        way.onRoute(WORLD, INTO_DOOR, 0);
        assertEquals(Set.of(), way.readAsTheyStand("nether", 1));
        doors.forbidden.clear();
        assertFalse(way.onRoute("nether", INTO_DOOR, 10));
        assertEquals(nether, doors.openTries.get(1));
    }

    // Rule: a refused door that somebody has opened meanwhile needs nothing: the route goes on.
    // Catches: a copy that gives up the route for a door that is open now.
    @Test
    void aRefusedDoorOpenedBySomebodyIsNoReasonToGiveUp() {
        doors.forbidden.add(DOOR);
        way.onRoute(WORLD, INTO_DOOR, 0);
        doors.openDoor(DOOR);
        assertFalse(way.onRoute(WORLD, INTO_DOOR, 10));
        assertEquals(1, doors.openTries.size());
    }
}
