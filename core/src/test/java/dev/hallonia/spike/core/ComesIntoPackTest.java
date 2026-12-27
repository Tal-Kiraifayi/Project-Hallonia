package dev.hallonia.spike.core;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.hallonia.spike.core.ComesIntoPack.Click;
import dev.hallonia.spike.core.ComesIntoPack.Move;
import java.util.Optional;
import org.junit.jupiter.api.Test;

/** Expectations: the stored-record page, section 10.4: what comes into the pack is judged by what the click is now. */
class ComesIntoPackTest {
    private static Optional<Move<String>> of(Click click, boolean inPack, String current, String cursor,
                                             String hotbar) {
        return ComesIntoPack.of(click, inPack, current, cursor, hotbar, item -> item == null || item.isEmpty(),
                item -> item != null && item.startsWith("bundle"));
    }

    @Test
    void aLeftOrRightClickWithSomethingHeldPutsItIntoThePackSlotAndDisplacesWhatIsThere() {
        assertEquals(new Move<>("paper", "stick", false), of(Click.LEFT, true, "stick", "paper", null).orElseThrow());
        assertEquals(new Move<>("paper", null, false), of(Click.RIGHT, true, "", "paper", null).orElseThrow());
    }

    @Test
    void anEmptyCursorOnAnOccupiedSlotIsNothingToJudgeUntilAHandlerFillsTheCursor() {
        assertTrue(of(Click.LEFT, true, "stick", "", null).isEmpty());
        assertTrue(of(Click.LEFT, true, "stick", null, null).isEmpty());
        // The same click, judged again with what the cursor holds by then, is a swap.
        assertEquals("paper", of(Click.LEFT, true, "stick", "paper", null).orElseThrow().incoming());
    }

    @Test
    void aNumberKeyBringsInWhateverTheHotbarSlotHoldsNow() {
        assertEquals(new Move<>("paper", "stick", false),
                of(Click.NUMBER_KEY, true, "stick", "", "paper").orElseThrow());
        assertEquals(new Move<>("paper", null, false), of(Click.NUMBER_KEY, true, "", "", "paper").orElseThrow());
        assertTrue(of(Click.NUMBER_KEY, true, "stick", "", "").isEmpty());
        assertTrue(of(Click.NUMBER_KEY, true, "", "", null).isEmpty());
    }

    @Test
    void aShiftClickInTheOwnersInventoryGoesWhereTheGameSendsIt() {
        assertEquals(new Move<>("paper", null, true), of(Click.SHIFT_LEFT, false, "paper", "", null).orElseThrow());
        assertEquals(new Move<>("paper", null, true), of(Click.SHIFT_RIGHT, false, "paper", "", null).orElseThrow());
        assertTrue(of(Click.SHIFT_LEFT, false, "", "", null).isEmpty());
        assertTrue(of(Click.SHIFT_LEFT, true, "paper", "", null).isEmpty());
    }

    @Test
    void noOtherClickPutsAnythingIn() {
        for (Click click : Click.values()) {
            if (click == Click.LEFT || click == Click.RIGHT || click == Click.NUMBER_KEY || click == Click.SHIFT_LEFT
                    || click == Click.SHIFT_RIGHT) {
                continue;
            }
            assertTrue(of(click, true, "stick", "paper", "paper").isEmpty(), click + " in the pack");
            assertTrue(of(click, false, "paper", "paper", "paper").isEmpty(), click + " outside it");
        }
    }

    @Test
    void anItemPutOntoABundleInTheSlotDisplacesNothing() {
        assertEquals(new Move<>("paper", null, false), of(Click.LEFT, true, "bundle", "paper", null).orElseThrow());
        assertEquals(new Move<>("paper", null, false),
                of(Click.NUMBER_KEY, true, "bundle", "", "paper").orElseThrow());
        assertEquals(new Move<>("paper", "stick", false), of(Click.LEFT, true, "stick", "paper", null).orElseThrow());
    }

    @Test
    void aBundleOnTheCursorOrTheHotbarGivesNoCreditForTheSlot() {
        assertEquals(new Move<>("bundle", null, false), of(Click.LEFT, true, "stick", "bundle", null).orElseThrow());
        assertEquals(new Move<>("bundle", null, false),
                of(Click.NUMBER_KEY, true, "stick", "", "bundle").orElseThrow());
    }

    @Test
    void aLeftClickOutsideThePackPutsNothingIn() {
        assertTrue(of(Click.LEFT, false, "stick", "paper", null).isEmpty());
        assertTrue(of(Click.NUMBER_KEY, false, "stick", "", "paper").isEmpty());
    }

    @Test
    void aClickTypeTheGameHasThatThisDoesNotKnowIsOther() {
        assertEquals(Click.OTHER, Click.named("SOMETHING_NEW"));
        assertEquals(Click.NUMBER_KEY, Click.named("NUMBER_KEY"));
    }
}
