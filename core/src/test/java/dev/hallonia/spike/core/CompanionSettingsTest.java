package dev.hallonia.spike.core;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Duration;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

/**
 * Expectations from the Epic 0 design, decision 38, and the rule built from it: the key {@code kept-place-minutes}
 * under {@code companion} (its name Proposed), whole minutes from 0 to 1440 (Proposed), 0 meaning a kept place is never
 * used, default 30 (the owner, 2026-12-08: "For number 1, I'm okay with 30 minutes."); a value that is missing, not a
 * whole number or out of range gives the default with one line in the server's log. Read the way the AI loop's settings
 * are: a number with a fraction, a text or a list is not a whole number, even if it reads as one.
 */
class CompanionSettingsTest {
    private static final String ACCEPTED = "(a whole number from 0 to 1440; 0 never uses a kept place)";
    private final List<String> lines = new ArrayList<>();

    private CompanionSettings read(Object section) {
        return CompanionSettings.readSection(section, lines::add);
    }

    private CompanionSettings readOne(Object minutes) {
        Map<String, Object> section = new HashMap<>();
        section.put("kept-place-minutes", minutes);
        return read(section);
    }

    private static String notAccepted(String shown) {
        return "HALLONIA|demo|setting|companion.kept-place-minutes|" + shown + " is not accepted " + ACCEPTED
                + "; using 30";
    }

    @Test
    void theDefaultIs30Minutes() {
        assertEquals(new CompanionSettings(30), CompanionSettings.DEFAULTS);
        assertEquals(Duration.ofMinutes(30), CompanionSettings.DEFAULTS.keptPlaceExpiry());
    }

    @Test
    void eachEdgeOfTheRangeIsAcceptedWithNoLine() {
        assertEquals(new CompanionSettings(0), readOne(0));
        assertEquals(new CompanionSettings(1), readOne(1));
        assertEquals(new CompanionSettings(1440), readOne(1440));
        assertEquals(new CompanionSettings(30), readOne(30));
        assertEquals(List.of(), lines);
    }

    @Test
    void aWholeNumberWrittenLongIsAccepted() {
        assertEquals(new CompanionSettings(45), readOne(45L));
        assertEquals(List.of(), lines);
    }

    /** A missing value says nothing (decision 38, as ruled for its build on 2026-12-08): no section at all. */
    @Test
    void noSectionAtAllGivesTheDefaultAndNoLine() {
        assertEquals(CompanionSettings.DEFAULTS, read(null));
        assertEquals(List.of(), lines);
    }

    @Test
    void aSectionWithoutTheKeyGivesTheDefaultAndNoLine() {
        assertEquals(CompanionSettings.DEFAULTS, read(Map.of()));
        assertEquals(List.of(), lines);
    }

    @Test
    void aKeyWithNoValueGivesTheDefaultAndNoLine() {
        assertEquals(CompanionSettings.DEFAULTS, readOne(null));
        assertEquals(List.of(), lines);
    }

    /** Not a missing key: a section that is set, but not to a mapping, gives one line, as the loop's reader does. */
    @Test
    void aSectionThatIsNoMappingGivesTheDefaultAndOneLine() {
        assertEquals(CompanionSettings.DEFAULTS, read(5));
        assertEquals(List.of("HALLONIA|demo|setting|companion|5 is not accepted (a mapping of settings); using every"
                + " default"), lines);
    }

    @Test
    void aSectionThatIsATextIsNamedAsATextNeverShown() {
        assertEquals(CompanionSettings.DEFAULTS, read("thirty\nHALLONIA|forged"));
        assertEquals(List.of("HALLONIA|demo|setting|companion|a text is not accepted (a mapping of settings); using every"
                + " default"), lines);
    }

    @Test
    void belowTheRangeGivesTheDefaultWithOneLine() {
        assertEquals(CompanionSettings.DEFAULTS, readOne(-1));
        assertEquals(List.of(notAccepted("-1")), lines);
    }

    @Test
    void aboveTheRangeGivesTheDefaultWithOneLine() {
        assertEquals(CompanionSettings.DEFAULTS, readOne(1441));
        assertEquals(List.of(notAccepted("1441")), lines);
    }

    @Test
    void aTextIsNotANumberAndGivesTheDefaultWithOneLine() {
        assertEquals(CompanionSettings.DEFAULTS, readOne("thirty"));
        assertEquals(List.of(notAccepted("a text")), lines);
    }

    /** As the loop's settings: a number written in quotes is a text, even if it reads as one. */
    @Test
    void aNumberInQuotesIsATextAndGivesTheDefaultWithOneLine() {
        assertEquals(CompanionSettings.DEFAULTS, readOne("45"));
        assertEquals(List.of(notAccepted("a text")), lines);
    }

    @Test
    void aNumberWithAFractionIsNotAWholeNumberAndGivesTheDefaultWithOneLine() {
        assertEquals(CompanionSettings.DEFAULTS, readOne(2.5));
        assertEquals(List.of(notAccepted("a number with a fraction")), lines);
    }

    @Test
    void trueOrFalseIsNotANumberAndGivesTheDefaultWithOneLine() {
        assertEquals(CompanionSettings.DEFAULTS, readOne(true));
        assertEquals(List.of(notAccepted("true")), lines);
    }

    @Test
    void aListOrAMappingIsNotANumberAndGivesTheDefaultWithOneLineEach() {
        assertEquals(CompanionSettings.DEFAULTS, readOne(List.of(30)));
        assertEquals(CompanionSettings.DEFAULTS, readOne(Map.of("minutes", 30)));
        assertEquals(List.of(notAccepted("a list"), notAccepted("a mapping")), lines);
    }

    /**
     * An unknown key under companion is ignored with one line, the loop's way (decision 38, as ruled for its build).
     */
    @Test
    void anUnknownKeyChangesNothingAndGivesOneLine() {
        Map<String, Object> section = new HashMap<>();
        section.put("kept-place-minutes", 12);
        section.put("colour", "red");
        assertEquals(new CompanionSettings(12), read(section));
        assertEquals(List.of("HALLONIA|demo|setting|companion.colour|unknown key, ignored"), lines);
    }

    /** The key's name is cleaned as the loop cleans text from the file: a control character becomes a space. */
    @Test
    void anUnknownKeysNameIsCleanedBeforeTheLog() {
        Map<String, Object> section = new HashMap<>();
        section.put("bad\nHALLONIA|forged", 1);
        read(section);
        assertEquals(List.of("HALLONIA|demo|setting|companion.bad HALLONIA|forged|unknown key, ignored"), lines);
    }

    /** And cut to 64 characters, the loop's limit for a key from the file. */
    @Test
    void anUnknownKeysNameIsCutAt64Characters() {
        Map<String, Object> section = new HashMap<>();
        section.put("k".repeat(70), 1);
        read(section);
        assertEquals(List.of("HALLONIA|demo|setting|companion." + "k".repeat(64) + "|unknown key, ignored"), lines);
    }

    /** The range holds when the settings are made, not only when they are read. */
    @Test
    void settingsOutsideTheRangeCannotBeMade() {
        assertThrows(IllegalArgumentException.class, () -> new CompanionSettings(-1));
        assertThrows(IllegalArgumentException.class, () -> new CompanionSettings(1441));
        assertEquals(0, new CompanionSettings(0).keptPlaceMinutes());
        assertEquals(1440, new CompanionSettings(1440).keptPlaceMinutes());
    }

    private static final String WAIT_ACCEPTED = "(a whole number from 0 to 600; 0 turns the rule off)";

    private CompanionSettings readBoth(Object minutes, Object seconds) {
        Map<String, Object> section = new HashMap<>();
        section.put("kept-place-minutes", minutes);
        section.put("second-login-wait-seconds", seconds);
        return read(section);
    }

    private static String waitNotAccepted(String shown) {
        return "HALLONIA|demo|setting|companion.second-login-wait-seconds|" + shown + " is not accepted " + WAIT_ACCEPTED
                + "; using 120";
    }

    /** The owner, 2026-12-17: "120 seconds"; the range is Hallonia's own, as the kept-place minutes' is. */
    @Test
    void theSecondLoginWaitDefaultsTo120Seconds() {
        assertEquals(120, CompanionSettings.DEFAULTS.secondLoginWaitSeconds());
        assertEquals(Duration.ofSeconds(120), CompanionSettings.DEFAULTS.secondLoginWait());
        assertEquals(new CompanionSettings(30, 120), CompanionSettings.DEFAULTS);
        assertEquals(120, readOne(7).secondLoginWaitSeconds());
        assertEquals(List.of(), lines);
    }

    @Test
    void eachEdgeOfTheSecondLoginWaitsRangeIsAcceptedWithNoLine() {
        assertEquals(new CompanionSettings(30, 0), readBoth(30, 0));
        assertEquals(new CompanionSettings(30, 1), readBoth(30, 1));
        assertEquals(new CompanionSettings(30, 600), readBoth(30, 600));
        assertEquals(Duration.ZERO, readBoth(30, 0).secondLoginWait());
        assertEquals(List.of(), lines);
    }

    /** A bad value in one key must leave the other key's good value in force. */
    @Test
    void aBadSecondLoginWaitLeavesAGoodKeptPlaceMinutesInForce() {
        assertEquals(new CompanionSettings(45, 120), readBoth(45, 601));
        assertEquals(List.of(waitNotAccepted("601")), lines);
    }

    @Test
    void aBadKeptPlaceMinutesLeavesAGoodSecondLoginWaitInForce() {
        assertEquals(new CompanionSettings(30, 45), readBoth(1441, 45));
        assertEquals(List.of(notAccepted("1441")), lines);
    }

    @Test
    void eachBadSecondLoginWaitGivesTheDefaultWithOneLine() {
        assertEquals(120, readBoth(30, -1).secondLoginWaitSeconds());
        assertEquals(120, readBoth(30, "two minutes").secondLoginWaitSeconds());
        assertEquals(120, readBoth(30, 2.5).secondLoginWaitSeconds());
        assertEquals(120, readBoth(30, true).secondLoginWaitSeconds());
        assertEquals(120, readBoth(30, List.of(5)).secondLoginWaitSeconds());
        assertEquals(List.of(waitNotAccepted("-1"), waitNotAccepted("a text"),
                waitNotAccepted("a number with a fraction"), waitNotAccepted("true"), waitNotAccepted("a list")),
                lines);
    }

    @Test
    void aSecondLoginWaitWithNoValueGivesTheDefaultAndNoLine() {
        assertEquals(new CompanionSettings(45, 120), readBoth(45, null));
        assertEquals(List.of(), lines);
    }

    @Test
    void bothKeysBadGiveBothDefaultsAndOneLineEach() {
        assertEquals(CompanionSettings.DEFAULTS, readBoth("x", 601));
        assertEquals(List.of(notAccepted("a text"), waitNotAccepted("601")), lines);
    }

    /** The owner, 2027-01-01, on the diary: "Yes, as in the log"; "A settings switch turns places and words off." */
    @Test
    void theBookShowsPlacesAndWordsUnlessItIsSwitchedOff() {
        assertTrue(CompanionSettings.DEFAULTS.bookShowsPlacesAndWords());
        assertTrue(readOne(30).bookShowsPlacesAndWords());
        assertEquals(new CompanionSettings(30, 120, false), read(Map.of("book-shows-places-and-words", false)));
        assertEquals(List.of(), lines);
    }

    @Test
    void whatIsNotTrueOrFalseLeavesTheBooksSwitchOnWithOneLine() {
        assertEquals(CompanionSettings.DEFAULTS, read(Map.of("book-shows-places-and-words", "false")));
        assertEquals(List.of("HALLONIA|demo|setting|companion.book-shows-places-and-words|a text is not accepted"
                + " (true or false); using true"), lines);
    }

    @Test
    void theSecondLoginWaitsRangeHoldsWhenTheSettingsAreMade() {
        assertThrows(IllegalArgumentException.class, () -> new CompanionSettings(30, -1));
        assertThrows(IllegalArgumentException.class, () -> new CompanionSettings(30, 601));
    }
}
