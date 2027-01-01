package dev.hallonia.spike.core;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;

/** {@link ServerDoors}: that its parts share one list. Expectations from docs/doors-and-gates-design.md, D3 and D9. */
class ServerDoorsTest {
    private static final String WORLD = "world";
    private static final Cell BEFORE = new Cell(9, 64, 10);
    private static final Cell IN = new Cell(10, 64, 10);
    private static final Doors.Place DOOR = new Doors.Place(WORLD, IN);
    private static final UUID OWNER = new UUID(1, 1);

    private final FakeDoors world = new FakeDoors();
    private final ServerDoors doors = new ServerDoors(world);

    @Test
    void aDoorThatOneCompanionOpenedIsClosedOnceNobodyIsNear() {
        world.closedDoor(DOOR);
        doors.forOneOf(world).onRoute(WORLD, new Step(BEFORE, IN), 0);
        assertEquals(List.of(DOOR), world.openTries);
        for (int tick = 0; tick < OpenedDoors.UNWANTED_TICKS + 2; tick++) {
            doors.tick(Map.of(), List.of());
        }
        assertEquals(List.of(DOOR), world.closes);
    }

    @Test
    void theStopClosesItAtOnce() {
        world.closedDoor(DOOR);
        doors.forOneOf(world).onRoute(WORLD, new Step(BEFORE, IN), 0);
        doors.stop();
        assertEquals(List.of(DOOR), world.closes);
    }

    @Test
    void aDoorTheOwnerLeftOpenIsClosedBehindTheCompanionThatFollowsThem() {
        world.closedDoor(DOOR);
        ownerAt(9.5);
        doors.clicked(OWNER, DOOR);
        world.openDoor(DOOR);
        ownerAt(10.5);
        ownerAt(11.5);
        for (double x : new double[] {9.5, 10.5, 11.5}) {
            Position at = new Position(WORLD, x, 64.0, 10.5);
            doors.tick(Map.of(OWNER, new Position(WORLD, 14.5, 64.0, 10.5)), List.of(new OpenedDoors.Companion(
                    new UUID(0, 1), at, at.cell(), Optional.empty(), List.of(), Optional.of(OWNER))));
        }
        for (int tick = 0; tick < OpenedDoors.UNWANTED_TICKS + 2; tick++) {
            doors.tick(Map.of(), List.of());
        }
        assertEquals(List.of(DOOR), world.closes);
    }

    private void ownerAt(double x) {
        doors.tick(Map.of(OWNER, new Position(WORLD, x, 64.0, 10.5)), List.of());
    }
}
