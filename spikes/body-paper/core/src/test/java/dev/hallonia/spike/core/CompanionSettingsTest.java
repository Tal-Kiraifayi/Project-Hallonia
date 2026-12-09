package dev.hallonia.spike.core;

import static org.junit.jupiter.api.Assertions.assertEquals;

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
        return "SPIKE|demo|setting|companion.kept-place-minutes|" + shown + " is not accepted " + ACCEPTED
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

    @Test
    void noSectionAtAllIsMissingWithOneLine() {
        assertEquals(CompanionSettings.DEFAULTS, read(null));
        assertEquals(List.of("SPIKE|demo|setting|companion.kept-place-minutes|missing; using 30"), lines);
    }

    @Test
    void aSectionWithoutTheKeyIsMissingWithOneLine() {
        assertEquals(CompanionSettings.DEFAULTS, read(Map.of()));
        assertEquals(List.of("SPIKE|demo|setting|companion.kept-place-minutes|missing; using 30"), lines);
    }

    @Test
    void aKeyWithNoValueIsMissingWithOneLine() {
        assertEquals(CompanionSettings.DEFAULTS, readOne(null));
        assertEquals(List.of("SPIKE|demo|setting|companion.kept-place-minutes|missing; using 30"), lines);
    }

    @Test
    void aSectionThatIsNoMappingHasTheKeyMissingWithOneLine() {
        assertEquals(CompanionSettings.DEFAULTS, read(5));
        assertEquals(List.of("SPIKE|demo|setting|companion.kept-place-minutes|missing (companion is not a mapping);"
                + " using 30"), lines);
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

    @Test
    void anotherKeyBesideItChangesNothingAndSaysNothing() {
        Map<String, Object> section = new HashMap<>();
        section.put("kept-place-minutes", 12);
        section.put("colour", "red");
        assertEquals(new CompanionSettings(12), read(section));
        assertEquals(List.of(), lines);
    }
}
