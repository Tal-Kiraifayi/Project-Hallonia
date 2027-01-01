package dev.hallonia.spike.core;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

/** The lines told when a following companion finds no way, or cannot keep up, written out in full, and how often. */
class NoWayNoticeTest {
    private static final String WORLD = "world";
    private static final Facing NORTH = new Facing(0.0F, 0.0F);
    private final List<String> logged = new ArrayList<>();
    private final FakeOwner owner = new FakeOwner(at(0.5, 100.0, 0.5), NORTH);
    private final NoWayNotice notice = new NoWayNotice("Wren", owner, logged::add);

    private static Position at(double x, double y, double z) {
        return new Position(WORLD, x, y, z);
    }

    /** The owner's words of 2026-12-06 (#59), with "they" by their rule of 2026-12-08. Blocks below 0 round down. */
    @Test
    void theCannotFindAWayLineSaysWhereTheyWait() {
        assertEquals("Wren cannot find a way to you. They wait at -4 64 8.",
                NoWayNotice.cannotFindAWay("Wren", at(-3.5, 64.0, 8.5)));
    }

    /** The owner's words of 2026-12-31 (#45), for a door on the way that they may not open. */
    @Test
    void theDoorLineSaysWhyItIsShutAndWhereTheyWait() {
        assertEquals("Ranger may not open a door on the way to you: this place is protected, or you may not build here."
                        + " They wait at 10 64 20.",
                NoWayNotice.mayNotOpenADoor("Ranger", at(10.5, 64.0, 20.5)));
    }

    /** It names the companion by the name it is given, whatever it is. */
    @Test
    void theCannotKeepUpLineCarriesTheNameGiven() {
        assertEquals("Wren cannot keep up with you. They wait at 3 101 8.",
                NoWayNotice.cannotKeepUp("Wren", at(3.5, 101.0, 8.5)));
    }

    /** leftBehind is "said once". Catches a second call that tells the owner again or logs again. */
    @Test
    void leftBehindTellsTheOwnerAndLogsOnceHoweverOftenItIsCalled() {
        notice.leftBehind(at(3.5, 101.0, 8.5), "too far");
        notice.leftBehind(at(3.5, 101.0, 8.5), "too far");

        assertEquals(List.of("Wren cannot keep up with you. They wait at 3 101 8."), owner.told());
        assertEquals(1, logged.size());
    }

    /**
     * "The log gets where it stands and why". Only what the line holds is asserted, not its wording: the body's block
     * coordinates in order (the owner stands at 0 100 0, so they cannot come from the owner) and the reason.
     */
    @Test
    void leftBehindLogsWhereTheBodyStandsAndWhy() {
        notice.leftBehind(at(3.5, 101.0, 8.5), "range Q7");

        assertEquals(1, logged.size());
        assertTrue(logged.get(0).matches(".*\\b3\\D+101\\D+8\\b.*"), logged.get(0));
        assertTrue(logged.get(0).contains("range Q7"), logged.get(0));
    }

    /**
     * Fenced in, it is told once while it lasts, and "again only after it has reached its owner since". Catches a line
     * told on each tick, and one never told a second time.
     */
    @Test
    void noWayIsToldOnceUntilItHasBeenWithItsOwnerAgain() {
        BlockWorld penned = new BlockWorld().floor(-9, -9, 9, 9);
        for (int dx = -1; dx <= 1; dx++) {
            for (int dz = -1; dz <= 1; dz++) {
                if (dx != 0 || dz != 0) {
                    penned.block(dx, 1, dz, BlockWorld.FENCE);
                }
            }
        }
        FakeSteeredBody body = new FakeSteeredBody(at(0.5, 1.0, 0.5));
        Steering steering = new Steering(body, new FakeGround().with(WORLD, penned), () -> true, WayTurns.unlimited());
        String line = "Wren cannot find a way to you. They wait at 0 1 0.";

        follow(steering, body, 6.5, 50);
        assertEquals(List.of(line), owner.told(), "50 ticks fenced in");
        follow(steering, body, 2.5, 1);
        follow(steering, body, 6.5, 50);
        assertEquals(List.of(line, line), owner.told(), "its owner beside it, then off again");
    }

    private void follow(Steering steering, FakeSteeredBody body, double ownerX, int ticks) {
        owner.moveTo(at(ownerX, 1.0, 0.5), NORTH);
        for (int tick = 0; tick < ticks; tick++) {
            body.lives();
            steering.tick(owner.position());
            notice.update(steering);
        }
    }
}
