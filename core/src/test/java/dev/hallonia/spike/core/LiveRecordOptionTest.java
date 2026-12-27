package dev.hallonia.spike.core;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

/** The expected values are the page's rule (10.8, slice 8): the option counts in the start check's world only. */
class LiveRecordOptionTest {
    private static final String CHECK_WORLD = "check-world";

    @Test
    void countsInTheStartChecksWorld() {
        LiveRecordOption option = LiveRecordOption.of("live", CHECK_WORLD, CHECK_WORLD);
        assertTrue(option.live());
        assertTrue(option.line().isPresent());
    }

    @Test
    void isIgnoredInAnotherWorldAndSaysSo() {
        LiveRecordOption option = LiveRecordOption.of("live", "world", CHECK_WORLD);
        assertFalse(option.live());
        assertTrue(option.line().orElseThrow().contains("ignored"));
    }

    @Test
    void isIgnoredWithAnotherValue() {
        LiveRecordOption option = LiveRecordOption.of("yes", CHECK_WORLD, CHECK_WORLD);
        assertFalse(option.live());
        assertTrue(option.line().isPresent());
    }

    @Test
    void notGivenSaysNothingAndChangesNothing() {
        assertEquals(new LiveRecordOption(false, java.util.Optional.empty()),
                LiveRecordOption.of(null, CHECK_WORLD, CHECK_WORLD));
        assertEquals(new LiveRecordOption(false, java.util.Optional.empty()),
                LiveRecordOption.of("", "world", CHECK_WORLD));
    }
}
