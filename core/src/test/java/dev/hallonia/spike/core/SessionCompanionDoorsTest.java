package dev.hallonia.spike.core;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Function;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * {@link SessionCompanion} and the doors on its way. Expectations from docs/doors-and-gates-design.md, D1, D3 and D9. A
 * wall crosses the floor at x 2, with a shut door in it at z 0; the body is put beside the door on the west side, and
 * its owner is in the east. Walking does not move the body.
 */
class SessionCompanionDoorsTest {
    private static final String WORLD = "world";
    private static final UUID ID = new UUID(0, 1);
    private static final Doors.Place DOOR = new Doors.Place(WORLD, new Cell(2, 1, 0));
    private static final Position BESIDE_THE_DOOR = new Position(WORLD, 1.5, 1.0, 0.5);
    private static final int A_FEW_TICKS = 5;

    private final FakeDoors doors = new FakeDoors();
    private final ServerDoors serverDoors = new ServerDoors(doors);
    private final AtomicInteger serverTick = new AtomicInteger();
    private final BlockWorld shut = wall();
    private final BlockWorld open = wall().remove(2, 1, 0).remove(2, 2, 0);
    private final List<FakeBody> made = new ArrayList<>();
    private Position ownerAt = new Position(WORLD, -6.5, 1.0, 0.5);
    private final Owner owner = new Owner() {
        @Override
        public Position position() {
            return ownerAt;
        }

        @Override
        public Facing facing() {
            return new Facing(0.0F, 0.0F);
        }

        @Override
        public boolean isSneaking() {
            return false;
        }

        @Override
        public void tell(String line) {
        }
    };
    private final Ground ground = new Ground() {
        @Override
        public Optional<Terrain> terrainOf(String world) {
            return Optional.of(doors.isClosedAndOpenable(DOOR) ? shut : open);
        }

        @Override
        public Optional<Terrain> terrainAsIfOpened(String world, Set<Doors.Place> asTheyStand) {
            return asTheyStand.contains(DOOR) ? terrainOf(world) : Optional.of(open);
        }

        @Override
        public boolean isChunkLoadedAt(Position at) {
            return true;
        }

        /** Only for the body that is made again: the presence loads the chunk where the last one stood, by design. */
        @Override
        public void loadChunkAt(Position at) {
            assertEquals(BESIDE_THE_DOOR, at, "the only place whose chunk is loaded");
        }
    };
    private final Function<String, BodyMaker<FakeBody>> bodies = name -> standing -> {
        made.add(new FakeBody(name, standing, new ArrayList<>()));
        return Optional.of(made.getLast());
    };
    private CompanionSession<Owner, SessionCompanion<FakeBody>> session;

    private static BlockWorld wall() {
        return new BlockWorld().floor(-20, -20, 20, 20).wall(2, -20, 2, 20);
    }

    @BeforeEach
    void joined() {
        doors.closedDoor(DOOR);
        SessionWords words = new SessionWords("Wren", "T|", JoinLines::welcome);
        session = new CompanionSession<>(words, SessionCompanion.maker(words, bodies, ground,
                WayTurns.unlimited(), (FakeBody body) -> {
                }, (OwnerSeat<Owner> seat) -> new FakeReturnWorld(seat), line -> {
                }), new JoinRule(CompanionSettings.DEFAULTS, () -> Instant.EPOCH), SessionListener.none(), line -> {
                }, Duration.ZERO, () -> Instant.EPOCH);
        session.joined(ID, owner);
        made.getFirst().moveTo(new Standing(BESIDE_THE_DOOR, new Facing(0.0F, 0.0F)));
        ownerAt = new Position(WORLD, 6.5, 1.0, 0.5);
    }

    private SessionCompanion<FakeBody> companion() {
        return session.companionOf(ID).orElseThrow();
    }

    private void fewTicks() {
        for (int tick = 0; tick < A_FEW_TICKS; tick++) {
            serverTick.incrementAndGet();
            made.getLast().lives();
            session.tick();
        }
    }

    private void isGivenItsPart() {
        companion().opensDoors(serverDoors.forOneOf(doors), serverTick::get);
    }

    @Test
    void itOpensTheDoorOnItsWayOnceItWasGivenItsPart() {
        fewTicks();
        assertEquals(List.of(), doors.openTries, "before");
        isGivenItsPart();
        for (int i = 0; i < 20 && doors.openTries.isEmpty(); i++) { // The search that found no way is made again later.
            fewTicks();
        }
        assertEquals(List.of(DOOR), doors.openTries);
    }

    /** What its owner may not open is not asked about again by a new body, and a new body opens doors at all. */
    @Test
    void aNewBodyGoesOnWithTheSamePart() {
        isGivenItsPart();
        doors.forbidden.add(DOOR);
        fewTicks();
        assertEquals(1, doors.openTries.size(), "asked by the first body");
        made.getFirst().goneWithItsChunk();
        fewTicks();
        assertEquals(2, made.size(), "the scene: a second body where the first stood");
        assertEquals(1, doors.openTries.size(), "asked once more by the second");
        doors.forbidden.clear();
        serverTick.addAndGet(DoorsOnTheWay.FORBIDDEN_FOR_TICKS);
        for (int i = 0; i < 40 && doors.openTries.size() < 2; i++) {
            fewTicks();
        }
        assertEquals(List.of(DOOR, DOOR), doors.openTries, "asked once the five minutes are over");
    }

    @Test
    void onItsWayItNamesItsOwnerOnlyWhileItFollowsThem() {
        OpenedDoors.Companion follows = companion().onTheirWay(ID).orElseThrow();
        assertEquals(BESIDE_THE_DOOR, follows.at());
        assertEquals(new Cell(1, 1, 0), follows.from());
        assertEquals(Optional.of(ID), follows.following());
        companion().order(Stance.Order.HOLD);
        assertEquals(Optional.empty(), companion().onTheirWay(ID).orElseThrow().following());
    }

    @Test
    void withNoLivingBodyItIsOnNoWay() {
        made.getFirst().killed();
        assertTrue(companion().onTheirWay(ID).isEmpty(), "dead");
    }
}
