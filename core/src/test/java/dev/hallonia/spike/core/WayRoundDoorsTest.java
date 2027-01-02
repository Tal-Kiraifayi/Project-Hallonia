package dev.hallonia.spike.core;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.hallonia.spike.core.WayRound.Mode;
import dev.hallonia.spike.core.WayRound.Stride;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * {@link WayRound} for a body that opens the doors on its way. Expectations from docs/doors-and-gates-design.md, D1, D3
 * and section 5's rows for {@code WayRound}, and from the owner's answers of 2026-12-31. A row of floor along x, cells
 * 0 to 8, one wide, with a shut door in cell 2; the body starts at the middle of cell 1, beside it, and its leader is
 * past the door.
 */
class WayRoundDoorsTest {
    private static final String WORLD = "world";
    private static final double STOP = 3.0;
    private static final Position LEADER = at(6.5);
    private static final Cell BEFORE = new Cell(1, 1, 0);
    private static final Cell DOOR_CELL = new Cell(2, 1, 0);
    private static final Doors.Place DOOR = new Doors.Place(WORLD, DOOR_CELL);

    private final FakeDoors doors = new FakeDoors();
    private final OpenedDoors opened = new OpenedDoors(doors);
    private final BlockWorld blocks = new BlockWorld();
    private final AtomicInteger serverTick = new AtomicInteger();
    private final WayTurns turns = new WayTurns(serverTick::get);
    private Position place = at(1.5);
    private Position leader = LEADER;
    private final WalkingBody body = new WalkingBody() {
        @Override
        public Standing standing() {
            return new Standing(place, new Facing(0.0f, 0.0f));
        }

        @Override
        public boolean isOnTheGround() {
            return true;
        }
    };
    private WayRound round = new WayRound(body, new DoorGround(), serverTick::get, turns);

    /** The blocks, with a wall two tall where a door stands shut, but for the search only if it is told to look. */
    private final class DoorGround implements Ground {
        @Override
        public Optional<Terrain> terrainOf(String world) {
            return Optional.of(withShut(doors.data.keySet()));
        }

        @Override
        public Optional<Terrain> terrainAsIfOpened(String world, Set<Doors.Place> asTheyStand) {
            return Optional.of(withShut(asTheyStand));
        }

        private Terrain withShut(Set<Doors.Place> looked) {
            for (Doors.Place door : doors.data.keySet()) {
                Cell cell = door.cell();
                if (looked.contains(door) && doors.isClosedAndOpenable(door)) {
                    blocks.wall(cell.x(), cell.z(), cell.x(), cell.z());
                } else {
                    blocks.remove(cell.x(), 1, cell.z()).remove(cell.x(), 2, cell.z());
                }
            }
            return blocks;
        }

        @Override
        public boolean isChunkLoadedAt(Position at) {
            return true;
        }

        @Override
        public void loadChunkAt(Position at) {
            throw new AssertionError("nothing here loads a chunk");
        }
    }

    private static Position at(double x) {
        return new Position(WORLD, x, 1.0, 0.5);
    }

    @BeforeEach
    void setUp() {
        blocks.floor(0, 0, 8, 0);
        doors.closedDoor(DOOR);
        round.opensDoors(new DoorsOnTheWay(doors, opened), serverTick::get);
    }

    /** One tick of walking after the leader. */
    private Stride tick() {
        serverTick.incrementAndGet();
        round.noteWhereItStands();
        return round.stride(leader, STOP, false);
    }

    /** As the plugin does on every tick: it walks, and then the opened doors are looked at. */
    private void tickWithTheDoors() {
        tick();
        WayRound.Heading heading = round.heading();
        opened.tick(List.of(new OpenedDoors.Companion(new UUID(0, 1), place, heading.from(), heading.to(),
                heading.ahead())));
    }

    private void ticks(int times) {
        for (int i = 0; i < times; i++) {
            tick();
        }
    }

    /** At a door that its owner may not open: the search that finds the way, the question, and the search after it. */
    private void refusedAtTheDoor() {
        doors.forbidden.add(DOOR);
        ticks(2);
    }

    // Rule: the search plans through a shut door, and on the route the body opens it and goes on.
    // Catches: a copy that searches the world as it stands, or that walks at the leaf before it is open.
    @Test
    void itFindsTheWayThroughAShutDoorAndOpensIt() {
        assertTrue(tick().stands());
        assertEquals(Mode.ON_ROUTE, round.mode());
        assertEquals(List.of(), doors.openTries);

        assertEquals(at(2.5), tick().aim());
        assertEquals(List.of(DOOR), doors.openTries);
        assertEquals(BEFORE, doors.lastCameFrom);
    }

    // Rule: a body that opens no doors takes a shut one for a wall, as before.
    // Catches: a copy that plans through doors for everybody.
    @Test
    void aBodyThatOpensNoDoorsFindsNoWay() {
        round = new WayRound(body, new DoorGround(), serverTick::get, turns);
        ticks(2);
        assertEquals(Mode.NO_WAY, round.mode());
        assertFalse(round.isKeptOutByADoor());
        assertEquals(List.of(), doors.openTries);
    }

    // Rule: walking straight it opens nothing, also with a door further along the line.
    // Catches: a copy that opens the doors it walks towards.
    @Test
    void walkingStraightItOpensNothing() {
        place = at(0.5);
        assertEquals(LEADER, tick().aim());
        assertEquals(Mode.STRAIGHT, round.mode());
        assertEquals(List.of(), doors.openTries);
    }

    // Rule: at a door its owner may not open, with no other way, it stands, and it was the door that kept it out.
    // Catches: a copy that goes on at the door, or says only that there is no way.
    @Test
    void atAForbiddenDoorWithNoOtherWayItStandsAndIsKeptOut() {
        doors.forbidden.add(DOOR);
        tick();
        assertTrue(tick().stands());
        assertEquals(Mode.NO_WAY, round.mode());
        assertTrue(round.isKeptOutByADoor());
        assertFalse(round.hasNoWayAtAll());
        assertTrue(round.reason().contains("a door its owner may not open"), round.reason());
    }

    // Rule: a forbidden door anywhere its search came to is named, also far from it and with its leader shut in elsewhere.
    // Catches: a copy that gives up early though a door was refused, and so never comes to the door (by a copy of the
    // search outside the build, after 427 cells, where the look from the leader's side begins at 384).
    @Test
    void aForbiddenDoorFarOffIsStillNamedWhenItsLeaderIsShutInElsewhere() {
        blocks.floor(-16, -15, 1, 15).floor(-22, -1, -19, 1);
        refusedAtTheDoor();
        place = at(-10.5);
        leader = at(-20.5);
        int before = round.searches();
        for (int i = 0; i < 100 && round.searches() == before; i++) {
            tick();
        }
        assertEquals(before + 1, round.searches());
        assertEquals(Mode.NO_WAY, round.mode());
        assertTrue(round.isKeptOutByADoor());
        assertTrue(round.reason().contains("a door its owner may not open"), round.reason());
    }

    // Rule: the same with a leader beyond what one search reaches (33 blocks and more): it is behind, and it was the
    // door that kept it out.
    // Catches: a copy that says it cannot keep up with an owner behind a forbidden door.
    @Test
    void behindAForbiddenDoorWithItsLeaderFarOffItIsKeptOut() {
        doors.forbidden.add(DOOR);
        leader = at(46.5);
        ticks(2);
        assertEquals(1, doors.openTries.size());
        assertEquals(Mode.BEHIND, round.mode());
        assertTrue(round.isKeptOutByADoor());
        assertTrue(round.reason().contains("a door its owner may not open"), round.reason());

        round.leftBehind("in another world");
        assertFalse(round.isKeptOutByADoor());
    }

    // Rule: a door it opened on a way that it then gives up is closed, though it still stands beside it.
    // Catches: a copy that goes on naming the last step once it has no way, which holds the door open without end.
    @Test
    void aDoorOpenedOnAWayGivenUpIsClosed() {
        for (int i = 0; i < 100 && round.mode() != Mode.NO_WAY; i++) {
            tickWithTheDoors(); // The body is never moved, as if something else held it.
        }
        assertEquals(Mode.NO_WAY, round.mode());
        assertEquals(List.of(DOOR), doors.openTries);
        for (int i = 0; i < OpenedDoors.UNWANTED_TICKS; i++) {
            tickWithTheDoors();
        }
        assertEquals(List.of(DOOR), doors.closes);
    }

    // Rule: while it waits at a shut door, which may last, it holds no other door open that is further on.
    // Catches: a copy that names its whole route while it waits.
    @Test
    void waitingAtADoorItHoldsNoOtherDoorOpen() {
        doors.notNow = true;
        Doors.Place next = new Doors.Place(WORLD, new Cell(3, 1, 0));
        doors.openDoor(next);
        opened.opened(next, new Cell(4, 1, 0), "open");
        tick();
        for (int i = 0; i < OpenedDoors.UNWANTED_TICKS + 1; i++) {
            tickWithTheDoors();
        }
        assertTrue(round.isWaitingAtADoor());
        assertEquals(List.of(next), doors.closes);
    }

    // Rule: it asks again after five minutes, not before.
    // Catches: a copy that asks at each new search, about every 14 seconds.
    @Test
    void itAsksAgainAfterFiveMinutesAndNotBefore() {
        refusedAtTheDoor();
        assertEquals(1, doors.openTries.size());
        while (serverTick.get() < 2 + DoorsOnTheWay.FORBIDDEN_FOR_TICKS - 1) {
            tick();
        }
        assertEquals(1, doors.openTries.size());
        ticks(SearchBackoff.LONGEST_WAIT_TICKS + 2);
        assertEquals(2, doors.openTries.size());
    }

    // Rule: at its owner's word it looks for a way and asks at once.
    // Catches: a copy that keeps the refusal, or the wait between two searches.
    @Test
    void atItsOwnersWordItAsksAtOnce() {
        refusedAtTheDoor();
        doors.forbidden.clear();
        round.askDoorsAgain();
        tick();
        assertEquals(at(2.5), tick().aim());
        assertEquals(2, doors.openTries.size());
    }

    // Rule: with another way it takes that, and is not kept out.
    // Catches: a copy that stops at the first refusal.
    @Test
    void withAnotherWayItGoesRoundAForbiddenDoor() {
        blocks.floor(0, 1, 8, 3);
        blocks.wall(2, 1, 2, 2);
        refusedAtTheDoor();
        assertEquals(Mode.ON_ROUTE, round.mode());
        assertFalse(round.isKeptOutByADoor());
        assertFalse(round.heading().ahead().contains(DOOR_CELL));
    }

    // Rule: while the search after a refusal waits for its turn, the body stands and nobody is asked again.
    // Catches: a copy that walks on at the shut leaf until its turn comes.
    @Test
    void whileTheSearchAfterARefusalWaitsForItsTurnItStands() {
        doors.forbidden.add(DOOR);
        tick();
        for (int i = 0; i < 3; i++) {
            serverTick.incrementAndGet();
            for (int other = 0; other < WayTurns.MOST_AT_ONCE; other++) {
                assertTrue(turns.take(new Object()));
            }
            assertTrue(round.stride(LEADER, STOP, false).stands());
            assertTrue(round.isWaitingForATurn());
            turns.leave(round);
        }
        assertEquals(1, round.searches());
        assertEquals(1, doors.openTries.size());
        tick();
        assertEquals(Mode.NO_WAY, round.mode());
    }

    // Rule: at a door that can't be asked about now it stands for as long as that lasts, makes no new search and is
    // not stuck; then it goes on at once.
    // Catches: a copy that counts the wait as a step it is stuck on, which gives the route up after 40 ticks.
    @Test
    void itWaitsAtADoorThatCannotBeAskedAboutAndThenGoesOn() {
        doors.notNow = true;
        tick();
        for (int i = 0; i < 300; i++) {
            assertTrue(tick().stands());
            assertTrue(round.isWaitingAtADoor());
        }
        assertEquals(1, round.searches());
        assertEquals(Mode.ON_ROUTE, round.mode());

        doors.notNow = false;
        assertEquals(at(2.5), tick().aim());
        assertFalse(round.isWaitingAtADoor());
    }

    // Rule: a refused door is read as it stands: opened by somebody since, it is a way, and nobody is asked.
    // Catches: a copy that takes a refused door for a wall whatever stands there.
    @Test
    void aForbiddenDoorThatSomebodyOpenedIsAWay() {
        refusedAtTheDoor();
        doors.openDoor(DOOR);
        ticks(SearchBackoff.FIRST_WAIT_TICKS + 1);
        assertEquals(Mode.ON_ROUTE, round.mode());
        assertEquals(1, doors.openTries.size());
    }

    // Rule (D3): the door stays wanted by the body's step and its route, and by the next cell of a straight walk.
    // Catches: a copy that names only the cell it is in.
    @Test
    void itTellsTheStepItIsOnAndTheCellsAhead() {
        ticks(2);
        assertEquals(new WayRound.Heading(BEFORE, Optional.of(DOOR_CELL),
                List.of(new Cell(3, 1, 0), new Cell(4, 1, 0))), round.heading());

        round.forget();
        assertEquals(new WayRound.Heading(BEFORE, Optional.empty(), List.of()), round.heading());

        tick(); // The door is open now: straight on.
        assertEquals(Mode.STRAIGHT, round.mode());
        assertEquals(new WayRound.Heading(BEFORE, Optional.of(DOOR_CELL), List.of()), round.heading());
    }
}
