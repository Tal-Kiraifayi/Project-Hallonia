package dev.hallonia.spike.core.loop;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.hallonia.spike.core.StartMode;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

/**
 * Owner decision of 2026-12-29 (relayed): in a normal start nothing listens for an AI until the server owner switches
 * it on with {@code ai-loop.enabled: true}; a missing or a wrong value means off. The demo and the checks start from
 * {@link LoopSettings#DEFAULTS}, with the loop on.
 */
class NormalStartSettingsTest {
    private final List<String> lines = new ArrayList<>();

    private LoopSettings normalStartReads(Object section) {
        return LoopSettings.readSection(section, lines::add, LoopSettings.startingFrom(StartMode.NORMAL));
    }

    @Test
    void theNormalStartBeginsWithTheLoopOffAndTheDemoWithItOn() {
        assertFalse(LoopSettings.startingFrom(StartMode.NORMAL).enabled());
        assertTrue(LoopSettings.startingFrom(StartMode.DEMO).enabled());
        assertEquals(LoopSettings.DEFAULTS.withEnabled(false), LoopSettings.NORMAL_START);
    }

    @Test
    void switchedOnByTheFileTheLoopIsOnAndSaysNothing() {
        assertTrue(normalStartReads(Map.of("enabled", true)).enabled());
        assertEquals(List.of(), lines);
    }

    @Test
    void switchedOffByTheFileTheLoopIsOffAndSaysNothingAboutTheValue() {
        assertFalse(normalStartReads(Map.of("enabled", false)).enabled());
        assertEquals(List.of(), lines);
    }

    @Test
    void withNoSettingTheLoopIsOffInAnyShapeOfFile() {
        assertFalse(normalStartReads(null).enabled());
        assertFalse(normalStartReads(Map.of()).enabled());
        assertFalse(normalStartReads(Map.of("port", 25581)).enabled());
        assertEquals(List.of(), lines);
    }

    @Test
    void aWrongValueIsOffAndTheLineSaysSo() {
        assertFalse(normalStartReads(Map.of("enabled", "yes")).enabled());
        assertEquals(List.of("HALLONIA|ai-loop|setting|enabled|yes is not accepted (true or false); using false"), lines);
    }

    @Test
    void aSectionThatIsNoMappingIsOffToo() {
        assertFalse(normalStartReads(5).enabled());
        assertEquals(1, lines.size());
    }

    @Test
    void theOffLineSaysHowToSwitchItOn() {
        String line = EndpointStart.of(LoopSettings.NORMAL_START).offLine().orElseThrow();
        assertTrue(line.contains("port 25580 not opened"), line);
        assertTrue(line.contains("\"enabled: true\" under \"ai-loop:\""), line);
    }

    @Test
    void theDemoAndTheChecksKeepTheLoopOnWithNoSetting() {
        assertTrue(LoopSettings.readSection(null, lines::add, LoopSettings.startingFrom(StartMode.DEMO)).enabled());
        assertTrue(LoopSettings.readSection(Map.of(), lines::add).enabled());
    }
}
