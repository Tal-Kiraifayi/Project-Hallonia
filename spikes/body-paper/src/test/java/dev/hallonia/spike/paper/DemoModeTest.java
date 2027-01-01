package dev.hallonia.spike.paper;

import static org.junit.jupiter.api.Assertions.assertEquals;

import dev.hallonia.spike.core.CompanionSettings;
import org.junit.jupiter.api.Test;

/**
 * The line the server logs when the demo is ready, written out in full, at the settings that count minutes; the setting
 * at 0 is shown by a headless check. The owner, 2026-12-10: "Fix all four (Recommended)", to "less than 1 minute ago"
 * among them. The join's line moved to the core with the join's lines ({@code JoinLinesTest}).
 */
class DemoModeTest {
    private static final String UP_TO_THE_COUNT = "HALLONIA|demo|ready: join and a companion appears beside you, or where they"
            + " stood when you left if that is within 16 blocks and you left less than ";

    @Test
    void theReadyLineCountsOneMinute() {
        assertEquals(UP_TO_THE_COUNT + "1 minute ago", DemoMode.readyLine(new CompanionSettings(1)));
    }

    @Test
    void theReadyLineCountsSeveralMinutes() {
        assertEquals(UP_TO_THE_COUNT + "2 minutes ago", DemoMode.readyLine(new CompanionSettings(2)));
        assertEquals(UP_TO_THE_COUNT + "30 minutes ago", DemoMode.readyLine(new CompanionSettings(30)));
    }

    /** A second line, so that the ready line stays as it is: what a leave for a second login does. */
    @Test
    void theSecondLoginLineCountsTheSecondsTheCompanionWaits() {
        assertEquals("HALLONIA|demo|second-login: a leave caused by a second login of the same account keeps the"
                + " companion for up to 120 seconds (companion.second-login-wait-seconds)",
                DemoMode.secondLoginLine(CompanionSettings.DEFAULTS));
        assertEquals("HALLONIA|demo|second-login: a leave caused by a second login of the same account keeps the"
                + " companion for up to 1 second (companion.second-login-wait-seconds)",
                DemoMode.secondLoginLine(new CompanionSettings(30, 1)));
    }

    @Test
    void theSecondLoginLineSaysAZeroIsAnOrdinaryLeave() {
        assertEquals("HALLONIA|demo|second-login: a leave caused by a second login of the same account is an ordinary"
                + " leave (companion.second-login-wait-seconds is 0)",
                DemoMode.secondLoginLine(new CompanionSettings(30, 0)));
    }
}
