package dev.hallonia.spike.core;

import static org.junit.jupiter.api.Assertions.assertEquals;

import dev.hallonia.spike.core.Triage.Decision;
import dev.hallonia.spike.core.Triage.JobInHand;
import dev.hallonia.spike.core.Triage.Quadrant;
import dev.hallonia.spike.core.loop.TypedWord;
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
}
