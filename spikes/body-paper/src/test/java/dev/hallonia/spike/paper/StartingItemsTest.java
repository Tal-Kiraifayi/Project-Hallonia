package dev.hallonia.spike.paper;

import static org.junit.jupiter.api.Assertions.assertEquals;

import dev.hallonia.spike.core.StartMode;
import org.junit.jupiter.api.Test;

/**
 * Owner decision of 2026-12-29 (relayed): a normal start's new companion starts with nothing; the demo's (and so the
 * checks') with the iron kit and the 8 bread. What the nothing means for a pack is a headless check's
 * ({@code normal_start_new_companion_has_empty_hands_and_pack}).
 */
class StartingItemsTest {
    @Test
    void aNormalStartGivesNothing() {
        assertEquals(StartingItems.NOTHING, StartingItems.of(StartMode.NORMAL));
    }

    @Test
    void theDemoGivesTheKitAndTheBread() {
        assertEquals(StartingItems.KIT_AND_BREAD, StartingItems.of(StartMode.DEMO));
    }

    /** Nothing means nothing taken either: a companion that starts anew keeps the pack it has. */
    @Test
    void startingAnewWithNothingReplacesNoPack() {
        assertEquals(java.util.Optional.empty(), StartingItems.NOTHING.replacementPack("Ranger", null, line -> { }));
    }
}
