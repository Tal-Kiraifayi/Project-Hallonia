package dev.hallonia.spike.core.loop;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.HashSet;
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
        assertEquals("Scout heard you and carries on as before.", OwnerLine.HEARD_YOU.text("Scout"));
    }

    @Test
    void theTypedWordsThatRaiseTheVersionAreTheContractsListAndNoOthers() {
        assertEquals(Set.of("follow", "hold", "gather", "craft", "smelt", "resume", "drop", "come"),
                TypedWords.RAISE_THE_VERSION);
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
