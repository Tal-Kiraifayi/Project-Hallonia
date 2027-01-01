package dev.hallonia.spike.core;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.Optional;
import org.junit.jupiter.api.Test;

/** The lines as the owner confirmed them on 2026-12-28 (the stored-record page). */
class PackDoorLinesTest {
    @Test
    void whatMayComeInIsNotRefused() {
        assertEquals(Optional.empty(), refusal(RecordBound.DoorAnswer.TAKES));
    }

    @Test
    void aHeavyItemIsNamed() {
        assertEquals(Optional.of("written_book is too heavy to keep safely in the pack, so it is not taken in."),
                refusal(RecordBound.DoorAnswer.TOO_HEAVY));
    }

    @Test
    void whatIsKeptUnreadIsTheCompanions() {
        assertEquals(Optional.of("Wren still keeps things this server can't read, so there is no room for this."),
                refusal(RecordBound.DoorAnswer.KEPT_FILLS_IT));
    }

    @Test
    void anItemThatCannotBeWrittenIsNamed() {
        assertEquals("written_book cannot be saved, so it is not taken in.",
                PackDoorLines.cannotBeSaved("written_book"));
    }

    private static Optional<String> refusal(RecordBound.DoorAnswer answer) {
        return PackDoorLines.refusal(answer, "Wren", "written_book");
    }
}
