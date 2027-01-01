package dev.hallonia.spike.core;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.hallonia.spike.core.PackRules.Worn;
import java.util.Optional;
import java.util.Set;
import org.junit.jupiter.api.Test;

/** The pack's layout, each number written out as the screens and the stored records of earlier builds have it. */
class PackRulesTest {
    @Test
    void fourRowsAreCarriedAndTheWornRowFollows() {
        assertAll(
                () -> assertEquals(45, PackRules.SIZE),
                () -> assertEquals(36, PackRules.STORAGE_SLOTS),
                () -> assertEquals(Optional.of(Worn.HELMET), Worn.at(36)),
                () -> assertEquals(Optional.of(Worn.CHESTPLATE), Worn.at(37)),
                () -> assertEquals(Optional.of(Worn.LEGGINGS), Worn.at(38)),
                () -> assertEquals(Optional.of(Worn.BOOTS), Worn.at(39)),
                () -> assertEquals(Optional.of(Worn.MAIN_HAND), Worn.at(40)),
                () -> assertEquals(Optional.of(Worn.OFF_HAND), Worn.at(41)),
                () -> assertEquals(Optional.empty(), Worn.at(42)),
                () -> assertEquals(42, PackRules.CARRIED_SLOTS.size()),
                () -> assertEquals(41, PackRules.CARRIED_SLOTS.getLast()));
    }

    @Test
    void anArmourSlotTakesOnlyWhatIsWornThereAndAHandTakesAnything() {
        assertAll(
                () -> assertFalse(Worn.BOOTS.accepts(false)),
                () -> assertTrue(Worn.BOOTS.accepts(true)),
                () -> assertTrue(Worn.MAIN_HAND.accepts(false)),
                () -> assertTrue(Worn.OFF_HAND.accepts(false)));
    }

    @Test
    void aShiftClickPutsOnWhatHasItsSlotFree() {
        assertEquals(Optional.of(Worn.HELMET), shiftClicked(Worn.HELMET, Set.of(Worn.HELMET, Worn.BOOTS)));
    }

    @Test
    void aShiftClickPutsNothingOnWhereItsSlotIsTaken() {
        assertEquals(Optional.empty(), shiftClicked(Worn.HELMET, Set.of(Worn.BOOTS)));
    }

    @Test
    void aShiftClickNeverFillsTheMainHand() {
        assertEquals(Optional.empty(), shiftClicked(Worn.MAIN_HAND, Set.of(Worn.MAIN_HAND)));
    }

    private static Optional<Worn> shiftClicked(Worn madeFor, Set<Worn> free) {
        return PackRules.wornByAShiftClick(madeFor::equals, free::contains);
    }
}
