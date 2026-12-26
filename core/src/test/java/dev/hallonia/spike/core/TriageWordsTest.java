package dev.hallonia.spike.core;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import dev.hallonia.spike.core.Triage.Decision;
import dev.hallonia.spike.core.Triage.JobInHand;
import dev.hallonia.spike.core.Triage.Quadrant;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.Test;

/** Pins which typed words {@link Triage} places, as they were held as strings (M5, slice 1: no behaviour change). */
class TriageWordsTest {
    @Test
    void exactlyFiveWordsHaveAQuadrantAndTheOthersHaveNone() {
        Map<TypedWord, Quadrant> placed = Map.of(
                TypedWord.FOLLOW, Quadrant.DO,
                TypedWord.HOLD, Quadrant.DO,
                TypedWord.GATHER, Quadrant.SCHEDULE,
                TypedWord.CRAFT, Quadrant.SCHEDULE,
                TypedWord.SMELT, Quadrant.SCHEDULE);
        for (TypedWord word : TypedWord.values()) {
            assertEquals(Optional.ofNullable(placed.get(word)), Triage.quadrantOf(word.wire()), word.wire());
        }
    }

    /** {@code resume}, {@code drop} and {@code come} are typed words that Triage does not place: they ask the owner. */
    @Test
    void aTypedWordNotPlacedIsAskedAbout() {
        for (String word : new String[] {"resume", "drop", "come", "Follow", "fresh", "NO_CHANGE"}) {
            assertEquals(Optional.empty(), Triage.quadrantOf(word), word);
            for (JobInHand job : JobInHand.values()) {
                assertEquals(Decision.ASK_OWNER, Triage.decide(word, job), word);
            }
        }
    }

    /** As on main: a word that is not exactly a typed word's text is not placed, whatever its case or spaces. */
    @Test
    void aWordIsPlacedOnlyByItsExactText() {
        for (String word : new String[] {"", " ", "FOLLOW", "Follow", " follow", "follow ", "fol low"}) {
            assertEquals(Optional.empty(), Triage.quadrantOf(word), "[" + word + "]");
            assertEquals(Decision.ASK_OWNER, Triage.decide(word, JobInHand.NONE), "[" + word + "]");
        }
    }

    /** As on main, where the table's {@code Map.of} threw on null: a null word is a programming error, not unknown. */
    @Test
    void aNullWordThrows() {
        assertThrows(NullPointerException.class, () -> Triage.quadrantOf(null));
        assertThrows(NullPointerException.class, () -> Triage.decide((String) null, JobInHand.NONE));
    }

    /** As on main: an unplaced word never reads the job, so a null job still asks the owner; a placed word with none finds no row. */
    @Test
    void aNullJobIsAskedAbout() {
        assertEquals(Decision.ASK_OWNER, Triage.decide("dance", null));
        assertEquals(Decision.ASK_OWNER, Triage.decide("follow", null));
    }
}
