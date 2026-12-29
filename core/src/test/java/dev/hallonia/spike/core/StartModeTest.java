package dev.hallonia.spike.core;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/** Expected values from the design docs/design/normal-start.md: no flag, the demo's flag, and everything else. */
class StartModeTest {
    @Test
    void withNoFlagTheStartIsTheNormalOne() {
        assertEquals(Optional.of(StartMode.NORMAL), StartMode.of(null));
    }

    @Test
    void theDemosFlagStartsTheDemo() {
        assertEquals(Optional.of(StartMode.DEMO), StartMode.of("demo"));
    }

    /** The checks' own mode is no mode of the plugin, and a slip of the keyboard starts nothing. */
    @ParameterizedTest
    @ValueSource(strings = {"checks", "off", "Demo", "demo ", "normal", ""})
    void anyOtherValueIsNoMode(String asked) {
        assertEquals(Optional.empty(), StartMode.of(asked));
    }
}
