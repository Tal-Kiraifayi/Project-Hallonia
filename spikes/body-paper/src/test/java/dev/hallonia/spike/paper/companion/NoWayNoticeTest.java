package dev.hallonia.spike.paper.companion;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.hallonia.spike.paper.owner.Owner;
import dev.hallonia.spike.paper.owner.RespawnPoint;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.bukkit.Location;
import org.bukkit.entity.Mob;
import org.junit.jupiter.api.Test;

/**
 * The lines told when a following companion finds no way, or cannot keep up, written out in full. A place needs no
 * world here: only its blocks are read.
 */
class NoWayNoticeTest {
    /** The owner's words of 2026-12-06 (#59), with "they" by their rule of 2026-12-08. Blocks below 0 round down. */
    @Test
    void theCannotFindAWayLineSaysWhereTheyWait() {
        assertEquals("Wren cannot find a way to you. They wait at -4 64 8.",
                NoWayNotice.cannotFindAWay("Wren", new Location(null, -3.5, 64.0, 8.5)));
    }

    /** The owner's words of 2026-12-31 (#45), for a door on the way that they may not open. */
    @Test
    void theDoorLineSaysWhyItIsShutAndWhereTheyWait() {
        assertEquals("Ranger may not open a door on the way to you: this place is protected, or you may not build here."
                        + " They wait at 10 64 20.",
                NoWayNotice.mayNotOpenADoor("Ranger", new Location(null, 10.5, 64.0, 20.5)));
    }

    /** It names the companion by the name it is given, whatever it is. */
    @Test
    void theCannotKeepUpLineCarriesTheNameGiven() {
        assertEquals("Wren cannot keep up with you. They wait at 3 101 8.",
                NoWayNotice.cannotKeepUp("Wren", new Location(null, 3.5, 101.0, 8.5)));
    }

    /**
     * NoWayNotice.java:10, "each said once", and :52, leftBehind "said once, as above". Catches a second call that
     * tells the owner again or logs again.
     */
    @Test
    void leftBehindTellsTheOwnerAndLogsOnceHoweverOftenItIsCalled() {
        List<String> told = new ArrayList<>();
        List<String> logged = new ArrayList<>();
        NoWayNotice notice = new NoWayNotice("Wren", new FixedOwner(told), logged::add);
        Location at = new Location(null, 3.5, 101.0, 8.5);

        notice.leftBehind(at, "too far");
        notice.leftBehind(at, "too far");

        assertEquals(List.of("Wren cannot keep up with you. They wait at 3 101 8."), told);
        assertEquals(1, logged.size());
    }

    /**
     * NoWayNotice.java:11 to 12, "The log gets where it stands and why". Only what the line holds is asserted, not its
     * wording: the body's block coordinates in order (the owner stands at 0 100 0, so they cannot come from the
     * owner) and the reason.
     */
    @Test
    void leftBehindLogsWhereTheBodyStandsAndWhy() {
        List<String> logged = new ArrayList<>();
        NoWayNotice notice = new NoWayNotice("Wren", new FixedOwner(new ArrayList<>()), logged::add);

        notice.leftBehind(new Location(null, 3.5, 101.0, 8.5), "range Q7");

        assertEquals(1, logged.size());
        assertTrue(logged.get(0).matches(".*\\b3\\D+101\\D+8\\b.*"), logged.get(0));
        assertTrue(logged.get(0).contains("range Q7"), logged.get(0));
    }

    /** An owner standing at one place, with no world, whose lines are kept. */
    private record FixedOwner(List<String> told) implements Owner {
        @Override
        public Location location() {
            return new Location(null, 0.5, 100.0, 0.5);
        }

        @Override
        public boolean isSleeping() {
            return false;
        }

        @Override
        public boolean isSneaking() {
            return false;
        }

        @Override
        public boolean isDead() {
            return false;
        }

        @Override
        public Optional<RespawnPoint> respawnPoint() {
            return Optional.empty();
        }

        @Override
        public boolean hasId(UUID entityId) {
            return false;
        }

        @Override
        public boolean isTargetOf(Mob mob) {
            return false;
        }

        @Override
        public dev.hallonia.spike.paper.owner.ProtectedPlaces protectedPlaces() {
            return dev.hallonia.spike.paper.ScriptedPlaces.OPEN;
        }

        @Override
        public void tell(String message) {
            told.add(message);
        }
    }
}
