package dev.hallonia.spike.core.loop;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;

/**
 * The owner's own words: the two lines of open points a2 and n, in the owner's words (decisions 19 and 21), and the
 * typed words that raise the version (loop contract, section 6, "Versions").
 */
class OwnerWordsTest {
    @Test
    void theLineOfOpenPointA2() {
        assertEquals("No AI is attached to Ranger.", OwnerLine.NO_AI_ATTACHED.text("Ranger"));
    }

    @Test
    void theLineOfOpenPointN() {
        assertEquals("Ranger heard you and carries on as before.", OwnerLine.HEARD_YOU.text("Ranger"));
    }

    @Test
    void eachLineTakesTheCompanionsName() {
        assertEquals("No AI is attached to Scout.", OwnerLine.NO_AI_ATTACHED.text("Scout"));
        assertEquals("Scout is trying to leave and does nothing meanwhile.", OwnerLine.STILL_LEAVING.text("Scout"));
        assertEquals("Scout has left. /companion come brings them back.", OwnerLine.HAS_LEFT.text("Scout"));
        assertEquals("Scout is back.", OwnerLine.IS_BACK.text("Scout"));
        assertEquals("Scout heard you and carries on as before.", OwnerLine.HEARD_YOU.text("Scout"));
    }

    /** What the owner must know as their companion leaves: that the pack is kept, how it comes back, what is lost. */
    @Test
    void theLineOfACompanionWhoLeavesBecauseTheAppWasClosed() {
        assertEquals("Ranger has left with their pack: their AI has not come back. /companion come brings them back."
                + " Their job was dropped, and if you log out before they are back, what they carry is lost.",
                OwnerLine.AI_NOT_BACK.text("Ranger"));
    }

    @Test
    void theTypedWordsThatRaiseTheVersionAreTheContractsListAndNoOthers() {
        assertEquals(Set.of("follow", "hold", "gather", "craft", "smelt", "resume", "drop", "come"),
                TypedWords.RAISE_THE_VERSION);
    }

    /**
     * Each word on the contract's list raises the version only when the order is taken on, not when it is typed (loop
     * contract, section 6; Proposed); the words the AI shares go by their outcome, as the AI's order does.
     */
    @Test
    void eachTypedWordSaysWhenItRaisesTheVersion() {
        assertEquals(Map.of(
                "follow", "the order is set: done",
                "hold", "the order is set: done",
                "gather", "taken on: started, or starts after the unit in hand",
                "resume", "taken on: resumed, busy, or waiting out of range",
                "craft", "the errand is taken on",
                "smelt", "the errand is taken on",
                "drop", "at least one waiting job is forgotten",
                "come", "it finds ground and the companion is brought; or it brings back one who had left by"
                        + " themselves, then also dead or with no ground"), TypedWords.RAISE_THE_VERSION_WHEN);
    }

    /** By outcome, for the AI's order and the typed words it shares (contract, section 6; Proposed). */
    @Test
    void theOutcomesThatRaiseTheVersion() {
        Set<Outcome> raising = Set.of(Outcome.DONE, Outcome.STARTED, Outcome.STARTS_AFTER_UNIT, Outcome.RESUMED,
                Outcome.BUSY, Outcome.WAITING_OUT_OF_RANGE);
        for (Outcome outcome : Outcome.values()) {
            assertEquals(raising.contains(outcome), outcome.raisesTheVersion(), outcome.wire());
        }
        assertFalse(Outcome.NO_CHANGE.raisesTheVersion());
        assertFalse(Outcome.NOTHING_WAITING.raisesTheVersion());
        assertFalse(Outcome.REFUSED_BACKLOG_FULL.raisesTheVersion());
        assertFalse(Outcome.REFUSED_ITEMS_IN_DOUBT.raisesTheVersion());
    }

    @Test
    void theOthersIncludeTheContractsListOfThem() {
        assertTrue(TypedWords.LEAVE_THE_VERSION.containsAll(
                Set.of("backlog", "pack", "trade", "kit", "pose", "skin", "swing", "hunger", "mob", "help")));
    }

    @Test
    void noWordIsOnBothLists() {
        Set<String> both = new HashSet<>(TypedWords.RAISE_THE_VERSION);
        both.retainAll(TypedWords.LEAVE_THE_VERSION);
        assertEquals(Set.of(), both);
    }
}
