package dev.hallonia.spike.paper;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.hallonia.spike.core.Hunger;
import dev.hallonia.spike.core.Resurrection;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.bukkit.Location;
import org.bukkit.entity.Mob;
import org.junit.jupiter.api.Test;

/**
 * The lines the owner is told when their companion is killed and comes back. A home needs no world here: only its name is
 * read.
 */
class RespawnTest {
    /** Vanilla {@code SharedConstants.TICKS_PER_SECOND}, written out. */
    private static final int GAME_TICKS_PER_SECOND = 20;
    private static final Pattern SECONDS = Pattern.compile(" in (\\d+) seconds?,");

    @Test
    void theKilledLineReadsInFull() {
        assertEquals("Ranger was killed. They come back at your bed in 5 seconds, once no monster is within 10 blocks there.",
                Respawn.killedLine("Ranger", new Home(null, "your bed")));
    }

    /** The line names the companion by the name it is given, whatever it is. */
    @Test
    void theKilledLineCarriesTheNameGiven() {
        assertEquals("Wren was killed. They come back at your bed in 5 seconds, once no monster is within 10 blocks there.",
                Respawn.killedLine("Wren", new Home(null, "your bed")));
    }

    /**
     * The expected number is taken from the countdown on purpose, unlike every other expected value in these tests: the
     * link between the countdown and the words is what this test checks, so that a change to the countdown cannot leave
     * the line saying the old time. Rounded up, as the death lines' clock rounds.
     */
    @Test
    void theKilledLineSaysTheCountdownInSeconds() {
        Matcher number = SECONDS.matcher(Respawn.killedLine("Ranger", new Home(null, "your bed")));
        assertTrue(number.find(), "the killed line names no seconds");
        int expected = (Resurrection.COUNTDOWN_TICKS + GAME_TICKS_PER_SECOND - 1) / GAME_TICKS_PER_SECOND;
        assertEquals(expected, Integer.parseInt(number.group(1)));
    }

    /**
     * The death and return parts as a companion's {@link Respawn} tells them, with the name it was made with, whatever it
     * is: killed; {@code come} on the first tick dead; the countdown run out with no ground at the bed, the hold told once;
     * {@code come} while held; and the return once there is ground. The owner's bed is a place with no world, so no
     * monster is asked about there; whether there is ground is the test's own answer.
     */
    @Test
    void theDeathAndReturnPartsCarryTheNameGiven() {
        List<String> told = new ArrayList<>();
        boolean[] ground = {false};
        Respawn respawn = new Respawn("Wren", ownerWithABed(told), new Hunger(), logged -> {
        }, () -> {
        }, () -> ground[0]);
        respawn.tick();
        assertEquals("Wren is dead. Resurrection at your bed in 00:05", respawn.comeLine());
        for (int tick = 0; tick < Resurrection.COUNTDOWN_TICKS; tick++) {
            respawn.tick();
        }
        assertEquals("Wren is dead. Wren cannot manifest here", respawn.comeLine());
        ground[0] = true;
        respawn.tick();
        assertEquals(List.of("Wren was killed. They come back at your bed in 5 seconds, once no monster is within 10 blocks"
                + " there.", "Wren cannot manifest here", "Wren is resurrected now at your bed."), told);
    }

    /** An owner who slept in a bed, at a place with no world, and whose lines are kept. */
    private static Owner ownerWithABed(List<String> told) {
        Location bed = new Location(null, 0.5, 100.0, 0.5);
        return new Owner() {
            @Override
            public Location location() {
                return bed.clone();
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
                return Optional.of(new RespawnPoint(bed, RespawnPoint.BED));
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
            public void tell(String message) {
                told.add(message);
            }
        };
    }
}
