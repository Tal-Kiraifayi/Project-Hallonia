package dev.hallonia.spike.paper;

import static org.junit.jupiter.api.Assertions.assertEquals;

import dev.hallonia.spike.core.JoinRule;
import org.junit.jupiter.api.Test;

/** The join's log line, written out in full. */
class DemoModeTest {
    /** The join rule's answer is named in words: lower case, each '_' a space. */
    @Test
    void theJoiningLineNamesTheAimInWords() {
        assertEquals("joining: more than a chunk away", DemoMode.joiningLine(JoinRule.Aim.MORE_THAN_A_CHUNK_AWAY));
    }

    /** Each answer of the rule reads as its own words. */
    @Test
    void theJoiningLineReadsForEachAim() {
        assertEquals("joining: no kept place", DemoMode.joiningLine(JoinRule.Aim.NO_KEPT_PLACE));
        assertEquals("joining: at the kept place", DemoMode.joiningLine(JoinRule.Aim.AT_THE_KEPT_PLACE));
    }
}
