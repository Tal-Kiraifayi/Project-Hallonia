package dev.hallonia.spike.core;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import dev.hallonia.spike.core.DeathLines.Values;
import java.util.Arrays;
import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * Expectations: the owner's six parts as typed on 2026-12-07, quoted in the item that asked for them, and the line
 * {@code /companion come} gives while dead: "Ranger is dead. Resurrection at your bed in 00:04". {@code $MM:SS} is the
 * countdown's ticks at 20 a second, the seconds rounded up (Proposed).
 */
class DeathLinesTest {
    private static final Values RANGER_AT_BED = Values.of("Ranger").at("your bed").in(80);

    @Test
    void theOwnersSixPartsInTheirOrder() {
        assertEquals(List.of("deathNotice", "resurrectTimer", "resurrectedStatus", "tooFarAway", "monsterNearby", "noValidLocation"),
                Arrays.stream(DeathLines.values()).map(DeathLines::name).toList());
    }

    @Test
    void deathNoticeAsTyped() {
        assertEquals("$name is dead.", DeathLines.deathNotice.words());
        assertEquals("Ranger is dead.", DeathLines.deathNotice.fill(Values.of("Ranger")));
    }

    @Test
    void resurrectTimerAsTyped() {
        assertEquals("Resurrection at $location in $MM:SS", DeathLines.resurrectTimer.words());
        assertEquals("Resurrection at your bed in 00:04", DeathLines.resurrectTimer.fill(RANGER_AT_BED));
    }

    @Test
    void resurrectedStatusAsTyped() {
        assertEquals("$name is resurrected now at $location.", DeathLines.resurrectedStatus.words());
        assertEquals("Ranger is resurrected now at your bed.", DeathLines.resurrectedStatus.fill(RANGER_AT_BED));
    }

    @Test
    void tooFarAwayAsTyped() {
        assertEquals("$name is too far away", DeathLines.tooFarAway.words());
        assertEquals("Ranger is too far away", DeathLines.tooFarAway.fill(Values.of("Ranger")));
    }

    /**
     * The whole line the owner is told, with the name given, whatever it is: the loop contract's W3 part {@code tooFarAway},
     * "$name is too far away", with "Wren" for {@code $name}.
     */
    @Test
    void theTooFarAwayLineCarriesTheNameGiven() {
        assertEquals("Wren is too far away", DeathLines.tooFarAwayLine("Wren"));
    }

    @Test
    void monsterNearbyAsTyped() {
        assertEquals("$name cannot resurrect until monsters are gone", DeathLines.monsterNearby.words());
        assertEquals("Ranger cannot resurrect until monsters are gone", DeathLines.monsterNearby.fill(Values.of("Ranger")));
    }

    @Test
    void noValidLocationAsTyped() {
        assertEquals("$name cannot manifest here", DeathLines.noValidLocation.words());
        assertEquals("Ranger cannot manifest here", DeathLines.noValidLocation.fill(Values.of("Ranger")));
    }

    @Test
    void twoPartsJoinedByOneSpace() {
        assertEquals("Ranger is dead. Resurrection at your bed in 00:04",
                DeathLines.join(DeathLines.deathNotice.fill(RANGER_AT_BED), DeathLines.resurrectTimer.fill(RANGER_AT_BED)));
    }

    @Test
    void theClockRoundsSecondsUp() {
        assertEquals("00:05", DeathLines.clock(100));
        assertEquals("00:05", DeathLines.clock(81));
        assertEquals("00:04", DeathLines.clock(80));
        assertEquals("00:02", DeathLines.clock(21));
        assertEquals("00:01", DeathLines.clock(20));
        assertEquals("00:01", DeathLines.clock(1));
    }

    @Test
    void theClockCountsMinutes() {
        assertEquals("01:01", DeathLines.clock(1201));
    }

    @Test
    void aStoppedCountdownHasNoClock() {
        assertThrows(IllegalArgumentException.class, () -> DeathLines.clock(0));
    }

    @Test
    void aValueThePartNamesMustBeGiven() {
        assertThrows(IllegalArgumentException.class, () -> DeathLines.resurrectTimer.fill(Values.of("Ranger").in(80)));
        assertThrows(IllegalArgumentException.class, () -> DeathLines.resurrectTimer.fill(Values.of("Ranger").at("your bed")));
    }

    @Test
    void aValueIsNotReadAsAPart() {
        assertEquals("$location is dead.", DeathLines.deathNotice.fill(Values.of("$location").at("your bed")));
    }
}
