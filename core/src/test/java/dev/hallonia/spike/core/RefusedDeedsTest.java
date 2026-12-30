package dev.hallonia.spike.core;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.hallonia.spike.core.RefusedDeeds.Deed;
import java.util.Optional;
import org.junit.jupiter.api.Test;

/** Issue 511, the owner's ruling of 2026-12-29: "after three refusals in one job the companion stops the job". */
class RefusedDeedsTest {
    private static final Deed CUT = new Deed("cut", "trees");
    private static final Deed PLANT = new Deed("plant", "saplings");
    private final RefusedDeeds refused = new RefusedDeeds();

    @Test
    void nothingRefusedIsNothingToTell() {
        assertFalse(refused.limitReached());
        assertEquals(Optional.empty(), refused.told());
    }

    /** Catches a limit of two, of four, and none. */
    @Test
    void theThirdRefusalReachesTheLimitAndNotTheSecond() {
        refused.refused(CUT);
        refused.refused(CUT);
        assertFalse(refused.limitReached());
        refused.refused(CUT);
        assertTrue(refused.limitReached());
    }

    /** "Three refusals in one job": of any kind together. Catches a count kept for each kind. */
    @Test
    void refusalsOfDifferentKindsCountTogether() {
        refused.refused(CUT);
        refused.refused(PLANT);
        refused.refused(CUT);
        assertTrue(refused.limitReached());
    }

    @Test
    void whatWasRefusedIsToldInOnePhraseInTheOrderItCame() {
        refused.refused(CUT);
        assertEquals(Optional.of("cut 1 of the trees"), refused.told());
        refused.refused(PLANT);
        refused.refused(CUT);
        assertEquals(Optional.of("cut 2 of the trees or plant 1 of the saplings"), refused.told());
    }
}
