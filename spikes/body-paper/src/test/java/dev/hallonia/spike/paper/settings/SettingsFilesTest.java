package dev.hallonia.spike.paper.settings;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.hallonia.spike.core.CompanionSettings;
import dev.hallonia.spike.core.loop.LoopSettings;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.logging.Handler;
import java.util.logging.LogRecord;
import java.util.logging.Logger;
import org.bukkit.configuration.MemoryConfiguration;
import org.junit.jupiter.api.Test;

/**
 * The two readers of the plugin's settings file, on a settings file held in memory: which section each reads, what a
 * missing section gives, and how the platform's nested sections reach the core. What the core makes of a section's
 * values is the core's own tests' ({@code CompanionSettingsTest}, {@code LoopSettingsTest}).
 */
class SettingsFilesTest {
    /**
     * CompanionSettingsFile.java:8, "Reads the {@code companion} section", and the Paper README's Settings: the two
     * keys are read under {@code companion}. Catches a reader that takes a key of the same name from the file's top
     * level or from another section, and one that hands the core the platform's section, which the core refuses with a
     * line.
     */
    @Test
    void theCompanionsSettingsAreReadFromTheirOwnSectionAndNowhereElse() {
        MemoryConfiguration file = new MemoryConfiguration();
        file.set("kept-place-minutes", 99);
        file.set("ai-loop.second-login-wait-seconds", 99);
        file.set("companion.kept-place-minutes", 7);
        file.set("companion.second-login-wait-seconds", 41);
        List<String> lines = new ArrayList<>();

        assertEquals(new CompanionSettings(7, 41), CompanionSettingsFile.read(file, lines::add));
        assertEquals(List.of(), lines);
    }

    /**
     * The Paper README's Settings: "A missing value gives the default and says nothing". Catches a reader that writes
     * a line, or reads another section, when the file has no {@code companion} section.
     */
    @Test
    void aFileWithNoCompanionSectionGivesTheDefaultsAndNoLine() {
        MemoryConfiguration file = new MemoryConfiguration();
        file.set("ai-loop.port", 25581);
        List<String> lines = new ArrayList<>();

        assertEquals(CompanionSettings.DEFAULTS, CompanionSettingsFile.read(file, lines::add));
        assertEquals(List.of(), lines);
    }

    /**
     * LoopSettingsFile.java:12, "a missing file or key gives the defaults, and no line". Catches a reader that warns,
     * or reads another section, when the file has no {@code ai-loop} section.
     */
    @Test
    void aFileWithNoLoopSectionGivesTheDefaultsAndNoWarning() {
        MemoryConfiguration file = new MemoryConfiguration();
        file.set("companion.kept-place-minutes", 7);
        List<String> warnings = new ArrayList<>();

        assertEquals(LoopSettings.DEFAULTS, LoopSettingsFile.read(file, logTo(warnings)));
        assertEquals(List.of(), warnings);
    }

    /**
     * Owner decision of 2026-12-29 (relayed): a normal start's file with no {@code ai-loop} section, or with no
     * {@code enabled} in it, gives the loop off; with {@code enabled: true} it is on. Catches a reader that takes the
     * demo's defaults in a normal start.
     */
    @Test
    void inANormalStartTheLoopIsOffUntilTheFileSwitchesItOn() {
        MemoryConfiguration none = new MemoryConfiguration();
        MemoryConfiguration port = new MemoryConfiguration();
        port.set("ai-loop.port", 25581);
        MemoryConfiguration on = new MemoryConfiguration();
        on.set("ai-loop.enabled", true);
        List<String> warnings = new ArrayList<>();

        assertFalse(LoopSettingsFile.read(none, logTo(warnings), LoopSettings.NORMAL_START).enabled());
        assertFalse(LoopSettingsFile.read(port, logTo(warnings), LoopSettings.NORMAL_START).enabled());
        assertTrue(LoopSettingsFile.read(on, logTo(warnings), LoopSettings.NORMAL_START).enabled());
        assertEquals(List.of(), warnings);
    }

    /**
     * LoopSettingsFile.java:28, "The platform's nested sections as plain maps, at every depth, so the core sees only
     * plain Java values". Catches a section left as the platform's own at any depth, and keys joined with dots.
     */
    @Test
    void nestedSectionsBecomePlainMapsAtEveryDepth() {
        MemoryConfiguration file = new MemoryConfiguration();
        file.createSection("a").createSection("b").set("c", 7);

        assertEquals(Map.of("a", Map.of("b", Map.of("c", 7))), LoopSettingsFile.plain(file));
    }

    /**
     * CompanionSettingsFile.java:9-10, "A value that is missing, not a whole number or out of range gives the default
     * with one line", and :22, "Each line about a value missing or refused goes to {@code log}"; the range is 0 to
     * 1440 minutes (core CompanionSettings.java:14). Catches a value past the range that is let through, one that
     * gives no line or more than one, a default that spoils the other key, and a log that is not the one given.
     */
    @Test
    void aKeptPlaceOutOfRangeGivesTheDefaultAndOneLineAndLeavesTheOtherKeyAlone() {
        MemoryConfiguration file = new MemoryConfiguration();
        file.set("companion.kept-place-minutes", 1441);
        file.set("companion.second-login-wait-seconds", 41);
        List<String> lines = new ArrayList<>();

        assertEquals(new CompanionSettings(CompanionSettings.DEFAULTS.keptPlaceMinutes(), 41),
                CompanionSettingsFile.read(file, lines::add));
        assertEquals(1, lines.size());
    }

    /** A logger that keeps each message it is given in {@code messages} and passes nothing on. */
    private static Logger logTo(List<String> messages) {
        Logger log = Logger.getAnonymousLogger();
        log.setUseParentHandlers(false);
        log.addHandler(new Handler() {
            @Override
            public void publish(LogRecord line) {
                messages.add(line.getMessage());
            }

            @Override
            public void flush() {
            }

            @Override
            public void close() {
            }
        });
        return log;
    }
}
