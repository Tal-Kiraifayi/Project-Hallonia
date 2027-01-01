package dev.hallonia.spike.core;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * Expectations from docs/doors-and-gates-design.md, D9 and question 2 of section 7. The door is in the cell (10, 64,
 * 10); the owner walks along x. Whether a door was reported is seen by what the list does with it: once a companion of
 * theirs, following, has gone through, a reported door is closed, and any other is left alone.
 */
class OwnerPassagesTest {
    private static final String WORLD = "world";
    private static final Doors.Place DOOR = new Doors.Place(WORLD, new Cell(10, 64, 10));
    private static final UUID OWNER = new UUID(1, 1);
    private static final UUID COMPANION = new UUID(0, 1);

    private FakeDoors doors;
    private OpenedDoors opened;
    private OwnerPassages passages;

    @BeforeEach
    void setUp() {
        doors = new FakeDoors();
        doors.closedDoor(DOOR);
        opened = new OpenedDoors(doors);
        passages = new OwnerPassages(doors, opened);
    }

    private void ownerAt(double... alongX) {
        for (double x : alongX) {
            passages.tick(Map.of(OWNER, new Position(WORLD, x, 64.0, 10.5)));
        }
    }

    /** The owner clicks the shut door, and it opens. */
    private void theOwnerOpensIt() {
        passages.clicked(OWNER, DOOR);
        doors.openDoor(DOOR);
    }

    /** A companion of theirs follows them through from the west; then ten ticks and more with nobody near. */
    private void aCompanionFollowsThrough() {
        for (double x : new double[] {9.5, 10.5, 11.5}) {
            Position at = new Position(WORLD, x, 64.0, 10.5);
            opened.tick(List.of(new OpenedDoors.Companion(COMPANION, at, at.cell(), Optional.empty(), List.of(),
                    Optional.of(OWNER))));
        }
        for (int tick = 0; tick < 12; tick++) {
            opened.tick(List.of());
        }
    }

    // Rule: a door that the owner opened, went through and left open is closed behind their companion.
    // Catches: a copy that reports nothing, or needs the door to be open as the owner comes near.
    @Test
    void aDoorTheOwnerWentThroughAndLeftOpenIsClosedBehindTheCompanion() {
        ownerAt(8.5, 9.5);
        theOwnerOpensIt();
        ownerAt(10.5, 11.5);
        aCompanionFollowsThrough();
        assertEquals(List.of(DOOR), doors.closes);
    }

    // Rule: the same for an owner who stood in the doorway as they opened it: a leaf at the far edge leaves room there.
    // Catches: a copy that notes the doorway only if the door is open as they step into it.
    @Test
    void aDoorOpenedFromWithinItsCellCounts() {
        ownerAt(9.5, 10.4);
        theOwnerOpensIt();
        ownerAt(11.2);
        aCompanionFollowsThrough();
        assertEquals(List.of(DOOR), doors.closes);
    }

    // Rule: a door that stood open before, that nobody was seen opening, is not touched (question 2).
    // Catches: a copy that reports every open door an owner goes through.
    @Test
    void aDoorThatStoodOpenBeforeIsLeftAlone() {
        doors.openDoor(DOOR);
        ownerAt(8.5, 9.5, 10.5, 11.5);
        aCompanionFollowsThrough();
        assertEquals(List.of(), doors.closes);
    }

    // Rule: a door that another player opens as the owner comes by is that player's (the owner's answer of 2026-12-26
    // is of a door that they leave open themselves).
    // Catches: a copy that takes any door it saw shut and then open for the owner's.
    @Test
    void aDoorThatAnotherPlayerOpenedIsLeftAlone() {
        ownerAt(8.5, 9.5);
        passages.clicked(new UUID(1, 2), DOOR);
        doors.openDoor(DOOR);
        ownerAt(10.5, 11.5);
        aCompanionFollowsThrough();
        assertEquals(List.of(), doors.closes);
    }

    // Rule: a click that did not open it, as one that a plugin refused, makes the door nobody's: opened later by
    // somebody else it is theirs.
    // Catches: a copy that goes by the click alone.
    @Test
    void aClickThatDidNotOpenItDoesNotCount() {
        ownerAt(8.5, 9.5);
        passages.clicked(OWNER, DOOR);
        ownerAt(9.5);
        doors.openDoor(DOOR);
        ownerAt(10.5, 11.5);
        aCompanionFollowsThrough();
        assertEquals(List.of(), doors.closes);
    }

    // Rule: opened on an earlier visit does not count: the owner has been away from it since.
    // Catches: a copy that never forgets a door they opened.
    @Test
    void aDoorOpenedBeforeTheOwnerWentAwayDoesNotCount() {
        ownerAt(9.5);
        theOwnerOpensIt();
        ownerAt(8.5, 7.5, 6.5, 5.5, 4.5, 3.5, 4.5, 5.5, 6.5, 7.5, 8.5, 9.5, 10.5, 11.5);
        aCompanionFollowsThrough();
        assertEquals(List.of(), doors.closes);
    }

    // Rule: who turns back in the doorway did not go through, nor who was put on the other side.
    // Catches: a copy that reports on leaving the doorway, whichever way.
    @Test
    void turningBackOrBeingPutElsewhereIsNoPassage() {
        ownerAt(9.5);
        theOwnerOpensIt();
        ownerAt(10.5, 9.5, 10.5, 14.5);
        aCompanionFollowsThrough();
        assertEquals(List.of(), doors.closes);
    }

    // Rule: a door that the owner shut behind them was not left open; what somebody does with it later is theirs.
    // Catches: a copy that reports it as it stood in the doorway.
    @Test
    void aDoorShutAgainAsTheyLeaveItIsNotReported() {
        ownerAt(9.5);
        theOwnerOpensIt();
        ownerAt(10.5);
        doors.closedDoor(DOOR);
        ownerAt(11.5);
        doors.openDoor(DOOR);
        aCompanionFollowsThrough();
        assertEquals(List.of(), doors.closes);
    }
}
