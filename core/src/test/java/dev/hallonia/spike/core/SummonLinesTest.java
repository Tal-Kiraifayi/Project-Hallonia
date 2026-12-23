package dev.hallonia.spike.core;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

/** The refused summon's line, written out here in full, not read from the class: the owner's words exactly. */
class SummonLinesTest {
    private static final String APPROVED =
            "No companion was summoned: the tag hallonia_spike_companion is kept for companions Hallonia makes.";

    /** The companion's tag gives the approved line. */
    @Test
    void theRefusedLineReadsAsApproved() {
        assertEquals(APPROVED, SummonLines.refused("hallonia_spike_companion"));
    }

    /** Another tag takes the companion's tag's place, and nothing else changes. */
    @Test
    void theRefusedLineNamesTheTagGiven() {
        assertEquals("No companion was summoned: the tag another_tag is kept for companions Hallonia makes.",
                SummonLines.refused("another_tag"));
    }
}
