package dev.hallonia.spike.core;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.hallonia.spike.core.DoorsOnTheWay.Passage;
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
        assertEquals(Passage.CLEAR, way.onRoute(WORLD, INTO_DOOR, 0));
        assertEquals(List.of(DOOR), doors.openTries);
        assertEquals("open", doors.data.get(DOOR));
        assertEquals(WEST, doors.lastCameFrom);
    }

    // Rule: a closed door in From is opened; the side it came from is the one opposite To.
    // Catches: a copy that looks only at To, or that takes To as the side.
    @Test
    void aClosedDoorInFromIsOpened() {
        assertEquals(Passage.CLEAR, way.onRoute(WORLD, OUT_OF_DOOR, 0));
        assertEquals(List.of(DOOR), doors.openTries);
        assertEquals(WEST, doors.lastCameFrom);
    }

    // Rule: a gate on a floor less than a block high, a dirt path, is in the cell above the feet: it is opened, in
    // From and in To, and it is the gate that is remembered.
    // Catches: a copy that looks in the cell of the feet alone, and presses against the gate.
    @Test
    void aGateAboveTheFeetIsOpened() {
        Step intoTheGate = new Step(WEST, DOOR_CELL.below());
        assertTrue(way.isShutOn(WORLD, intoTheGate));
        assertEquals(Passage.CLEAR, way.onRoute(WORLD, intoTheGate, 0));
        assertEquals(List.of(DOOR), doors.openTries);
        assertEquals(WEST, doors.lastCameFrom);

        doors.closedDoor(DOOR);
        doors.forbidden.add(DOOR);
        assertEquals(Passage.REFUSED, way.onRoute(WORLD, new Step(DOOR_CELL.below(), EAST), 1));
        assertEquals(Set.of(DOOR), way.readAsTheyStand(WORLD, 1));
    }

    // Rule: a door two cells above the feet is not in the way.
    // Catches: a copy that opens whatever hangs over the way.
    @Test
    void aGateHighOverTheWayIsNotOpened() {
        Cell under = DOOR_CELL.below().below();
        assertEquals(Passage.CLEAR, way.onRoute(WORLD, new Step(WEST.below().below(), under), 0));
        assertEquals(List.of(), doors.openTries);
    }

    // Rule: a door that is already open is not opened.
    // Catches: a copy that opens whatever stands in From or To.
    @Test
    void anOpenDoorIsNotOpened() {
        doors.openDoor(DOOR);
        assertEquals(Passage.CLEAR, way.onRoute(WORLD, INTO_DOOR, 0));
        assertEquals(List.of(), doors.openTries);
    }

    // Rule: only a door in From or To of the present step is opened, not one further along.
    // Catches: a copy that opens every closed door near the route.
    @Test
    void aDoorBeyondTheStepIsNotOpened() {
        assertEquals(Passage.CLEAR, way.onRoute(WORLD, new Step(new Cell(8, 64, 10), WEST), 0));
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
        assertEquals(Passage.CLEAR, way.onRoute(WORLD, INTO_DOOR, 0));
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
        assertEquals(Passage.REFUSED, way.onRoute(WORLD, INTO_DOOR, 1_000));
        assertEquals(Set.of(DOOR), way.readAsTheyStand(WORLD, 1_000));
        assertEquals("closed", doors.data.get(DOOR));
    }

    // Rule: a door its owner may not open is not asked about again for 6000 ticks, the owner's five minutes: not from
    // another side, not on another step. At 6000 it is.
    // Catches: a copy that forgets at 5999 or keeps to 6001, or after the 200 of a door shut again; one that remembers
    // by step instead of by door.
    @Test
    void aForbiddenDoorIsNotAskedAboutAgainForFiveMinutes() {
        doors.forbidden.add(DOOR);
        way.onRoute(WORLD, INTO_DOOR, 1_000);
        assertEquals(Passage.REFUSED, way.onRoute(WORLD, OUT_OF_DOOR, 1_200));
        assertEquals(Passage.REFUSED, way.onRoute(WORLD, BACK_INTO_DOOR, 6_999));
        assertEquals(Set.of(DOOR), way.readAsTheyStand(WORLD, 6_999));
        assertEquals(1, doors.openTries.size());
        assertEquals(Set.of(), way.readAsTheyStand(WORLD, 7_000));
        assertEquals(Passage.REFUSED, way.onRoute(WORLD, BACK_INTO_DOOR, 7_000));
        assertEquals(2, doors.openTries.size());
    }

    // Rule: the time runs from the refusal, and each refusal starts it anew.
    // Catches: a copy that does not start over after a second refusal.
    @Test
    void aSecondRefusalStartsTheTimeOver() {
        doors.forbidden.add(DOOR);
        way.onRoute(WORLD, INTO_DOOR, 0);
        way.onRoute(WORLD, INTO_DOOR, 6_000);
        assertEquals(2, doors.openTries.size());
        way.onRoute(WORLD, INTO_DOOR, 11_999);
        assertEquals(2, doors.openTries.size());
        way.onRoute(WORLD, INTO_DOOR, 12_000);
        assertEquals(3, doors.openTries.size());
    }

    // Rule: shut again while the body is still on the step for which it opened it is a refusal, and is not tried again.
    // Catches: a copy that opens it again on the same step, so that a door shut in its face is opened every tick.
    @Test
    void aDoorShutAgainOnTheSameStepIsARefusal() {
        assertEquals(Passage.CLEAR, way.onRoute(WORLD, INTO_DOOR, 500));
        doors.closedDoor(DOOR);
        assertEquals(Passage.REFUSED, way.onRoute(WORLD, INTO_DOOR, 501));
        assertEquals(1, doors.openTries.size());
        assertEquals(Set.of(DOOR), way.readAsTheyStand(WORLD, 501));
        assertEquals(Passage.REFUSED, way.onRoute(WORLD, INTO_DOOR, 699));
        assertEquals(1, doors.openTries.size());
        assertEquals(Passage.CLEAR, way.onRoute(WORLD, INTO_DOOR, 701));
        assertEquals(2, doors.openTries.size());
    }

    // Rule: a door that was opened, and closed behind the body, is opened again when it comes back at once: no refusal.
    // Catches: a copy that counts any second opening as a refusal.
    @Test
    void aDoorClosedBehindItIsOpenedAgainOnTheWayBack() {
        way.onRoute(WORLD, INTO_DOOR, 0);
        way.onRoute(WORLD, OUT_OF_DOOR, 1);
        doors.closedDoor(DOOR);
        assertEquals(Passage.CLEAR, way.onRoute(WORLD, BACK_INTO_DOOR, 2));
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
        assertEquals(Passage.CLEAR, way.onRoute(WORLD, INTO_DOOR, 50));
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
        assertEquals(Passage.REFUSED, other.onRoute(WORLD, INTO_DOOR, 10));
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
        assertEquals(Passage.CLEAR, way.onRoute("nether", INTO_DOOR, 10));
        assertEquals(nether, doors.openTries.get(1));
    }

    // Rule: a refused door that somebody has opened meanwhile needs nothing: the route goes on.
    // Catches: a copy that gives up the route for a door that is open now.
    @Test
    void aRefusedDoorOpenedBySomebodyIsNoReasonToGiveUp() {
        doors.forbidden.add(DOOR);
        way.onRoute(WORLD, INTO_DOOR, 0);
        doors.openDoor(DOOR);
        assertEquals(Passage.CLEAR, way.onRoute(WORLD, INTO_DOOR, 10));
        assertEquals(1, doors.openTries.size());
    }

    // Rule: at its owner's word (/companion come) it may ask at once about a door they could not open before.
    // Catches: a copy that keeps the refusal over the word, or that says there was none.
    @Test
    void afterItsRefusalsAreForgottenItAsksAtOnce() {
        doors.forbidden.add(DOOR);
        way.onRoute(WORLD, INTO_DOOR, 0);
        assertTrue(way.forgetRefusals());
        assertFalse(way.forgetRefusals());
        assertEquals(Set.of(), way.readAsTheyStand(WORLD, 1));
        way.onRoute(WORLD, INTO_DOOR, 1);
        assertEquals(2, doors.openTries.size());
    }

    // Rule: a door that can't be asked about now is no refusal: it waits, tries on the next tick, and then goes on.
    // Catches: a copy that gives up the route, or remembers it as refused.
    @Test
    void aDoorThatCannotBeAskedAboutNowIsWaitedFor() {
        doors.notNow = true;
        assertEquals(Passage.WAIT, way.onRoute(WORLD, INTO_DOOR, 0));
        assertEquals(Passage.WAIT, way.onRoute(WORLD, INTO_DOOR, 1));
        assertEquals(Set.of(), way.readAsTheyStand(WORLD, 1));
        doors.notNow = false;
        assertEquals(Passage.CLEAR, way.onRoute(WORLD, INTO_DOOR, 2));
        assertEquals("open", doors.data.get(DOOR));
    }

    // Rule: the door in To is left until the one in From is open.
    // Catches: a copy that asks about both, and tells of a door it is not at yet.
    @Test
    void theSecondDoorIsLeftWhileTheFirstIsShut() {
        doors.closedDoor(new Doors.Place(WORLD, EAST));
        doors.notNow = true;
        way.onRoute(WORLD, OUT_OF_DOOR, 0);
        assertEquals(List.of(DOOR), doors.openTries);
    }

    // Rule: a search that looked at a cell beside a door its owner may not open came as far as that door; not once
    // somebody opened it, not in another world, not after the five minutes.
    // Catches: a copy that blames any refused door, however far the search was from it.
    @Test
    void aForbiddenDoorIsFoundBesideTheCellsLookedAt() {
        doors.forbidden.add(DOOR);
        way.onRoute(WORLD, INTO_DOOR, 0);
        assertTrue(way.isForbiddenBeside(Set.of(WEST), WORLD, 1));
        assertTrue(way.isForbiddenBeside(Set.of(WEST.below()), WORLD, 1));
        assertFalse(way.isForbiddenBeside(Set.of(new Cell(8, 64, 10)), WORLD, 1));
        assertFalse(way.isForbiddenBeside(Set.of(WEST), "nether", 1));
        assertFalse(way.isForbiddenBeside(Set.of(WEST), WORLD, 6_000));
        doors.openDoor(DOOR);
        assertFalse(way.isForbiddenBeside(Set.of(WEST), WORLD, 1));
    }

    // Rule: only its owner's no is told as one; a door shut again in its face is not.
    // Catches: a copy that takes every refusal for the owner's.
    @Test
    void aDoorShutInItsFaceIsNotAForbiddenOne() {
        way.onRoute(WORLD, INTO_DOOR, 0);
        doors.closedDoor(DOOR);
        way.onRoute(WORLD, INTO_DOOR, 1);
        assertFalse(way.isForbiddenBeside(Set.of(WEST), WORLD, 2));
    }
}
