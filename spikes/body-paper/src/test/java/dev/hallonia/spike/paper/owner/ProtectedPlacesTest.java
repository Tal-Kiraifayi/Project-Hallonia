package dev.hallonia.spike.paper.owner;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.LinkedHashMap;
import java.util.Map;
import org.junit.jupiter.api.Test;

/** The words the owner reads when a place is refused. */
class ProtectedPlacesTest {
    /**
     * Design of 2026-12-29, section 4, "What refused tells the owner": the sentence, word for word, with the companion's
     * name and the thing varying.
     */
    @Test
    void theOwnerIsToldInTheDesignsSentence() {
        assertEquals("Ada may not use the furnace here: this place is protected, or you may not build here.",
                ProtectedPlaces.refusal("Ada", "the furnace"));
    }

    /**
     * A refusal on resume, after items were put in: the same message says how many of what was put in, and
     * leaves out what is back out (a count of 0).
     */
    @Test
    void theOwnerIsToldWhatWasPutIn() {
        Map<String, Integer> left = new LinkedHashMap<>();
        left.put("oak_log", 3);
        left.put("oak_planks", 0);
        left.put("coal", 1);
        assertEquals("Ada may not use the furnace here: this place is protected, or you may not build here."
                + " Put in before: 3 oak_log, 1 coal.", ProtectedPlaces.refusal("Ada", "the furnace", left));
    }

    /** With nothing left there, the sentence is the design's alone. */
    @Test
    void withNothingLeftThereTheSentenceIsTheDesignsAlone() {
        assertEquals(ProtectedPlaces.refusal("Ada", "the furnace"),
                ProtectedPlaces.refusal("Ada", "the furnace", Map.of("oak_log", 0)));
    }

    /** An owner who cannot be asked reads a sentence of its own that says nothing of a protected place. */
    @Test
    void anOwnerWhoIsAwayReadsAnotherSentence() {
        String away = "Ada may not use the furnace here while you are away: what you may do here can only be asked"
                + " while"
                + " you are in this world.";
        assertEquals(away, ProtectedPlaces.refusalWhileAway("Ada", "the furnace", Map.of()));
        assertEquals(away + " Put in before: 3 oak_log.",
                ProtectedPlaces.refusalWhileAway("Ada", "the furnace", Map.of("oak_log", 3)));
    }
}
