package dev.hallonia.spike.paper.errand;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.hallonia.spike.core.AskedOnce;
import dev.hallonia.spike.core.Pauses;
import org.junit.jupiter.api.Test;

/** After the third refused item no item is asked about any more (issue 511, decision record 14). */
class PickupAsksNoMoreTest {
    private final RefusedWork refusedWork = new RefusedWork();
    private final Pickup pickup = new Pickup((item, amount) -> { }, new AskedOnce(), refusedWork, new Pauses());

    @Test
    void aJobWithNothingRefusedAsks() {
        assertFalse(pickup.asksNoMore());
    }

    @Test
    void twoRefusedItemsStillAsk() {
        refusedWork.refused(RefusedWork.PICK_UP);
        refusedWork.refused(RefusedWork.PICK_UP);
        assertFalse(pickup.asksNoMore());
    }

    @Test
    void theThirdRefusedItemEndsTheAsking() {
        for (int refusals = 0; refusals < 3; refusals++) {
            refusedWork.refused(RefusedWork.PICK_UP);
        }
        assertTrue(pickup.asksNoMore());
    }
}
