package dev.hallonia.spike.paper.owner;

import static org.junit.jupiter.api.Assertions.assertEquals;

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
}
