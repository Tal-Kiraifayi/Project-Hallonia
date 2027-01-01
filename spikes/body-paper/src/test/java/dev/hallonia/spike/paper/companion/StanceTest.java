package dev.hallonia.spike.paper.companion;

import static org.junit.jupiter.api.Assertions.assertFalse;

import org.junit.jupiter.api.Test;

/** What the Paper side adds to the core's standing order, as far as it asks no owner and no body. */
class StanceTest {
    /**
     * Brought beside its owner: "with none ... it stays. True if moved". Catches a move tried with no
     * standing place: the steering here is null, so asking it anything throws.
     */
    @Test
    void withNoStandingPlaceItStaysAndTheSteeringIsNotAsked() {
        assertFalse(new Stance(null).moveTo(null, null));
    }
}
