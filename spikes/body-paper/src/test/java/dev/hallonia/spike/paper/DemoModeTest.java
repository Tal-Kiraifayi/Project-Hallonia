package dev.hallonia.spike.paper;

import static org.junit.jupiter.api.Assertions.assertEquals;

import dev.hallonia.spike.core.CompanionSettings;
import dev.hallonia.spike.core.JoinRule;
import org.junit.jupiter.api.Test;

/**
 * Two of the demo's log lines, written out in full. The join's line names the rule's answer. The line the server logs
 * when the demo is ready, at the settings that count minutes; the setting at 0 is shown by a headless check. The owner,
 * 2026-12-10: "Fix all four (Recommended)", to "less than 1 minute ago" among them.
 */
class DemoModeTest {
    private static final String UP_TO_THE_COUNT = "SPIKE|demo|ready: join and a companion appears beside you, or where they"
            + " stood when you left if that is within 16 blocks and you left less than ";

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

    @Test
    void theReadyLineCountsOneMinute() {
        assertEquals(UP_TO_THE_COUNT + "1 minute ago", DemoMode.readyLine(new CompanionSettings(1)));
    }

    @Test
    void theReadyLineCountsSeveralMinutes() {
        assertEquals(UP_TO_THE_COUNT + "2 minutes ago", DemoMode.readyLine(new CompanionSettings(2)));
        assertEquals(UP_TO_THE_COUNT + "30 minutes ago", DemoMode.readyLine(new CompanionSettings(30)));
    }
}
