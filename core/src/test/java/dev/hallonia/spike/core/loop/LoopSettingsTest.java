package dev.hallonia.spike.core.loop;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Duration;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.api.Test;

/**
 * The settings record and its rules (S0.2.1, criterion 7, and the table under it; the owner's decision 22 for ranges
 * and defaults; the design's decision 25 and the settings table for {@code enabled}, {@code owner} and unknown keys).
 */
class LoopSettingsTest {
    private final List<String> lines = new ArrayList<>();

    private LoopSettings read(Map<String, ?> section) {
        return LoopSettings.read(section, lines::add);
    }

    private LoopSettings readOne(String key, Object value) {
        Map<String, Object> section = new HashMap<>();
        section.put(key, value);
        return read(section);
    }

    @Test
    void aMissingSectionGivesEveryDefaultAndNoLine() {
        LoopSettings settings = read(Map.of());
        assertEquals(new LoopSettings(true, 25580, 45, 5, 120, 200, 300, 16, 30, ""), settings);
        assertEquals(List.of(), lines);
    }

    @Test
    void aKeyWithNoValueCountsAsMissing() {
        assertEquals(LoopSettings.DEFAULTS, readOne("port", null));
        assertEquals(List.of(), lines);
    }

    /** Each whole-number key at its two edges, accepted, and one past each, refused with the default and one line. */
    @ParameterizedTest
    @CsvSource({
        "port, 1024, 65535, 25580",
        "wait-seconds, 5, 45, 45",
        "nudge-minutes, 1, 60, 5",
        "gone-after-seconds, 60, 600, 120",
        "leave-after-seconds, 60, 600, 200",
        "calls-per-loop, 50, 10000, 300",
        "queue-length, 1, 256, 16",
        "log-days, 0, 365, 30",
    })
    void eachWholeNumberIsAcceptedAtItsEdgesAndRefusedPastThem(String key, int lowest, int highest, int byDefault) {
        assertEquals(lowest, valueOf(key, readOne(key, lowest)));
        assertEquals(highest, valueOf(key, readOne(key, highest)));
        assertEquals(List.of(), lines);
        assertEquals(byDefault, valueOf(key, readOne(key, lowest - 1)));
        assertEquals(byDefault, valueOf(key, readOne(key, highest + 1)));
        assertEquals(2, lines.size());
        assertTrue(lines.get(0).startsWith("HALLONIA|ai-loop|setting|" + key + "|" + (lowest - 1) + " is not accepted ("), lines.get(0));
        assertTrue(lines.get(1).endsWith("; using " + byDefault), lines.get(1));
    }

    @ParameterizedTest
    @CsvSource({"port", "wait-seconds", "nudge-minutes", "gone-after-seconds", "leave-after-seconds",
        "calls-per-loop", "queue-length", "log-days"})
    void aWholeNumberOfTheWrongTypeGivesTheDefaultAndOneLine(String key) {
        int byDefault = valueOf(key, LoopSettings.DEFAULTS);
        assertEquals(byDefault, valueOf(key, readOne(key, "twenty")));
        assertEquals(byDefault, valueOf(key, readOne(key, 30.5)));
        assertEquals(byDefault, valueOf(key, readOne(key, true)));
        assertEquals(3, lines.size());
    }

    @Test
    void theLineNamesTheKeyTheValueGivenWhatIsAcceptedAndTheValueUsed() {
        readOne("wait-seconds", 90);
        assertEquals(List.of("HALLONIA|ai-loop|setting|wait-seconds|90 is not accepted (a whole number from 5 to 45); using 45"), lines);
    }

    @Test
    void aLongWholeNumberOutOfRangeIsRefusedNotWrappedRound() {
        assertEquals(25580, readOne("port", 4_294_992_876L).port());
        assertEquals(1, lines.size());
    }

    @Test
    void enabledTakesTrueOrFalse() {
        assertFalse(readOne("enabled", false).enabled());
        assertTrue(readOne("enabled", true).enabled());
        assertEquals(List.of(), lines);
    }

    @Test
    void enabledOfTheWrongTypeGivesTheDefaultAndOneLine() {
        assertTrue(readOne("enabled", "off").enabled());
        assertEquals(List.of("HALLONIA|ai-loop|setting|enabled|off is not accepted (true or false); using true"), lines);
    }

    /** Epic 0 design, S0.2.1, settings table: 1 to 16 characters, codes 33 to 126, as the game's StringUtil.isValidPlayerName. */
    @Test
    void ownerAcceptsANameOfOneToSixteenPrintableCharacters() {
        assertEquals("a", readOne("owner", "a").owner());
        assertEquals("abcdefghijklmnop", readOne("owner", "abcdefghijklmnop").owner());
        assertEquals("!~", readOne("owner", "!~").owner());
        assertEquals("", readOne("owner", "").owner());
        assertEquals(List.of(), lines);
    }

    @ParameterizedTest
    @CsvSource(value = {"abcdefghijklmnopq", "with space", "del\u007f", "émile"}, ignoreLeadingAndTrailingWhitespace = false)
    void ownerOutsideTheGamesNameRuleIsEmptyWithOneLine(String name) {
        assertEquals("", readOne("owner", name).owner());
        assertEquals(1, lines.size());
        assertTrue(lines.getFirst().endsWith("; using \"\""), lines.getFirst());
    }

    @Test
    void theOwnerLineShowsNoMoreThanTheFirstSixteenCharacters() {
        readOne("owner", "abcdefghijklmnopqrstuvwxyz");
        assertEquals(List.of("HALLONIA|ai-loop|setting|owner|abcdefghijklmnop is not accepted "
                + "(empty, or 1 to 16 printable ASCII characters with no space); using \"\""), lines);
    }

    @Test
    void ownerOfTheWrongTypeIsEmptyWithOneLine() {
        assertEquals("", readOne("owner", 12345).owner());
        assertEquals(1, lines.size());
    }

    @Test
    void anUnknownKeyIsIgnoredWithOneLineNamingIt() {
        Map<String, Object> section = new LinkedHashMap<>();
        section.put("colour", "blue");
        section.put("port", 25581);
        section.put("wait-secs", 30);
        LoopSettings settings = read(section);
        assertEquals(LoopSettings.DEFAULTS.withPort(25581), settings);
        assertEquals(List.of("HALLONIA|ai-loop|setting|colour|unknown key, ignored",
                "HALLONIA|ai-loop|setting|wait-secs|unknown key, ignored"), lines);
    }

    /** A nested value is shown as what it is, not as the platform's own object text. */
    @Test
    void aMappingGivenForANumberIsShownAsAMapping() {
        readOne("port", Map.of("a", 1));
        assertEquals(List.of("HALLONIA|ai-loop|setting|port|a mapping is not accepted (a whole number from 1024 to 65535); "
                + "using 25580"), lines);
    }

    @Test
    void aListGivenForANumberIsShownAsAList() {
        readOne("queue-length", List.of(1, 2));
        assertEquals(List.of("HALLONIA|ai-loop|setting|queue-length|a list is not accepted (a whole number from 1 to 256); "
                + "using 16"), lines);
    }

    /** What the file holds under ai-loop, whatever it is. */
    @Test
    void noAiLoopSectionGivesEveryDefaultAndNoLine() {
        assertEquals(LoopSettings.DEFAULTS, LoopSettings.readSection(null, lines::add));
        assertEquals(List.of(), lines);
    }

    @Test
    void anAiLoopThatIsNotAMappingGivesEveryDefaultAndOneLine() {
        assertEquals(LoopSettings.DEFAULTS, LoopSettings.readSection(5, lines::add));
        assertEquals(List.of("HALLONIA|ai-loop|setting|ai-loop|5 is not accepted (a mapping of settings); using every default"),
                lines);
    }

    @Test
    void anAiLoopMappingIsRead() {
        assertEquals(LoopSettings.DEFAULTS.withPort(25581), LoopSettings.readSection(Map.of("port", 25581), lines::add));
        assertEquals(List.of(), lines);
    }

    /** Text from the file cannot start a second line, or flood one. */
    @Test
    void aNewLineOrOtherControlCharacterInAGivenValueBecomesASpace() {
        readOne("enabled", "yes\nHALLONIA|ai-loop|listening|forged\r\tend");
        assertEquals(1, lines.size());
        assertEquals("HALLONIA|ai-loop|setting|enabled|yes HALLONIA|ai-loop|listening|forged  end is not accepted "
                + "(true or false); using true", lines.getFirst());
    }

    @Test
    void anUnknownKeyWithANewLineIsOneLineCutTo64Characters() {
        Map<String, Object> section = new HashMap<>();
        section.put("bad\nkey" + "k".repeat(100), 1);
        read(section);
        assertEquals(List.of("HALLONIA|ai-loop|setting|bad key" + "k".repeat(57) + "|unknown key, ignored"), lines);
    }

    @Test
    void aLongGivenValueIsCutTo64Characters() {
        readOne("port", "p".repeat(100));
        assertEquals(List.of("HALLONIA|ai-loop|setting|port|" + "p".repeat(64)
                + " is not accepted (a whole number from 1024 to 65535); using 25580"), lines);
    }

    @Test
    void withNoOwnerNamedEveryPlayersCompanionIsDriven() {
        assertTrue(LoopSettings.DEFAULTS.drives("Alex"));
    }

    @Test
    void withAnOwnerNamedOnlyThatPlayersCompanionIsDrivenWhateverTheCase() {
        LoopSettings settings = readOne("owner", "Alex_1");
        assertTrue(settings.drives("alex_1"));
        assertTrue(settings.drives("ALEX_1"));
        assertFalse(settings.drives("Steve"));
    }

    /**
     * Contract section 8, lines 301, 307 and 308: the keys are {@code wait-seconds}, {@code nudge-minutes} and {@code
     * gone-after-seconds}, so the nudge interval is the one setting counted in minutes (LoopSettings.java:62, "{@code
     * nudge-minutes} of wall time"). 17 seconds, 3 minutes (180 seconds) and 137 seconds, each from its own key.
     * Catches a unit mix-up (minutes taken as seconds, seconds as minutes) and two settings read into each other's
     * field.
     */
    @Test
    void eachTimeSettingIsReadInItsOwnUnit() {
        LoopSettings settings = read(Map.of("wait-seconds", 17, "nudge-minutes", 3, "gone-after-seconds", 137,
                "leave-after-seconds", 251));
        assertEquals(List.of(), lines);
        assertEquals(Duration.ofSeconds(17), settings.waitLimit());
        assertEquals(Duration.ofSeconds(180), settings.nudgeInterval());
        assertEquals(Duration.ofSeconds(137), settings.goneAfter());
        assertEquals(Duration.ofSeconds(251), settings.leaveAfter());
    }

    private static int valueOf(String key, LoopSettings settings) {
        return switch (key) {
            case "port" -> settings.port();
            case "wait-seconds" -> settings.waitSeconds();
            case "nudge-minutes" -> settings.nudgeMinutes();
            case "gone-after-seconds" -> settings.goneAfterSeconds();
            case "leave-after-seconds" -> settings.leaveAfterSeconds();
            case "calls-per-loop" -> settings.callsPerLoop();
            case "queue-length" -> settings.queueLength();
            case "log-days" -> settings.logDays();
            default -> throw new IllegalArgumentException(key);
        };
    }
}
