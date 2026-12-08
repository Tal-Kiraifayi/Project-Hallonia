package dev.hallonia.spike.paper;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.hallonia.spike.core.Resurrection;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.junit.jupiter.api.Test;

/** The line the owner is told when their companion is killed. A home needs no world here: only its name is read. */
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
}
