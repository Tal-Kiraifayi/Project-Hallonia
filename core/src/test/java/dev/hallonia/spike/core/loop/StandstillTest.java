package dev.hallonia.spike.core.loop;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.hallonia.spike.core.WorkLines;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;

/**
 * Expectations: the owner's ruling of 2026-12-26 (a companion whose pack can't be saved stands still and says so until
 * saving works), and the task of that slice: the line comes once for each standstill.
 */
class StandstillTest {
    private static final Optional<Standstill> STANDS = Optional.of(Standstill.packNotSaved());
    private static final Optional<Standstill> GOES_ON = Optional.empty();
    private final StandstillNotice notice = new StandstillNotice();

    @Test
    void everyReasonRefusesAnOrderAndRaisesNoVersion() {
        for (Standstill why : List.of(Standstill.packNotSaved(), Standstill.playersNotSaved())) {
            assertTrue(why.refusal().isRefusal(), why.line());
            assertFalse(why.refusal().raisesTheVersion(), why.line());
        }
    }

    @Test
    void theTwoReasonsSayDifferentThings() {
        assertEquals(WorkLines.packNotSaved(), Standstill.packNotSaved().line());
        assertEquals(WorkLines.playersNotSaved(), Standstill.playersNotSaved().line());
        assertNotEquals(Standstill.packNotSaved().line(), Standstill.playersNotSaved().line());
    }

    @Test
    void nothingIsSaidWhileItGoesOn() {
        assertEquals(Optional.empty(), notice.toTell(GOES_ON));
        assertEquals(Optional.empty(), notice.toTell(GOES_ON));
    }

    @Test
    void itIsSaidOnceHoweverLongItLasts() {
        assertEquals(Optional.of(WorkLines.packNotSaved()), notice.toTell(STANDS));
        for (int tick = 0; tick < 100; tick++) {
            assertEquals(Optional.empty(), notice.toTell(STANDS));
        }
    }

    @Test
    void theNextStandstillIsSaidAgain() {
        notice.toTell(STANDS);
        assertEquals(Optional.empty(), notice.toTell(GOES_ON));
        assertEquals(Optional.of(WorkLines.packNotSaved()), notice.toTell(STANDS));
        assertEquals(Optional.empty(), notice.toTell(STANDS));
    }

    @Test
    void aReasonThatChangesOnTheWayIsNoNewStandstill() {
        notice.toTell(STANDS);
        assertEquals(Optional.empty(), notice.toTell(Optional.of(Standstill.playersNotSaved())));
    }
}
