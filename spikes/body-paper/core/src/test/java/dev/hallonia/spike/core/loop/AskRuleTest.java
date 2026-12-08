package dev.hallonia.spike.core.loop;

import static org.junit.jupiter.api.Assertions.assertEquals;

import dev.hallonia.spike.core.Presence;
import dev.hallonia.spike.core.loop.AskRule.Answer;
import java.util.Optional;
import org.junit.jupiter.api.Test;

/**
 * {@code /companion ask}: the order of its checks (Epic 0 design, S0.2.2, criterion 14; contract N9 and open point a2),
 * the first that applies being all that happens, and the owner's words trimmed (design, "Settled here").
 */
class AskRuleTest {
    private static final Optional<String> WORDS = Optional.of("stay here while I look around");
    private static final Optional<String> NONE = Optional.empty();

    @Test
    void noWordsGivesTheUsageLineBeforeAnyOtherCheck() {
        assertEquals(Answer.USAGE_LINE, AskRule.answer(NONE, Presence.NOT_ARRIVED, false, false));
        assertEquals(Answer.USAGE_LINE, AskRule.answer(NONE, Presence.HERE, true, true));
    }

    /**
     * A companion away, their body gone with an unloaded area: "too far away", as for the other typed words (the Epic 0
     * design, decision 37; Proposed for ask). After no words, before every other check.
     */
    @Test
    void awayGivesTooFarAwayAfterNoWordsAndBeforeEveryOtherCheck() {
        assertEquals(Answer.USAGE_LINE, AskRule.answer(NONE, Presence.AWAY, true, true));
        assertEquals(Answer.TOO_FAR_AWAY, AskRule.answer(WORDS, Presence.AWAY, false, false));
        assertEquals(Answer.TOO_FAR_AWAY, AskRule.answer(WORDS, Presence.AWAY, true, true));
    }

    @Test
    void notArrivedGivesTheWaitingLineBeforeTheDrivenAndAttachedChecks() {
        assertEquals(Answer.WAITING_LINE, AskRule.answer(WORDS, Presence.NOT_ARRIVED, false, false));
        assertEquals(Answer.WAITING_LINE, AskRule.answer(WORDS, Presence.NOT_ARRIVED, true, true));
    }

    @Test
    void aCompanionNotDrivenComesBeforeNoAiAttached() {
        assertEquals(Answer.NOT_DRIVEN, AskRule.answer(WORDS, Presence.HERE, false, false));
        assertEquals(Answer.NOT_DRIVEN, AskRule.answer(WORDS, Presence.HERE, false, true));
        assertEquals(Answer.NOT_DRIVEN, AskRule.answer(WORDS, Presence.DEAD, false, false));
        assertEquals(Answer.NOT_DRIVEN, AskRule.answer(WORDS, Presence.DEAD, false, true));
    }

    @Test
    void theOneDrivenWithNoAiAttachedIsToldSo() {
        assertEquals(Answer.NO_AI_ATTACHED, AskRule.answer(WORDS, Presence.HERE, true, false));
        assertEquals(Answer.NO_AI_ATTACHED, AskRule.answer(WORDS, Presence.DEAD, true, false));
    }

    @Test
    void onlyWhenNoCheckAppliesIsTheRequestRaised() {
        assertEquals(Answer.RAISED, AskRule.answer(WORDS, Presence.HERE, true, true));
        assertEquals(Answer.RAISED, AskRule.answer(WORDS, Presence.DEAD, true, true));
    }

    @Test
    void theWordsAreTrimmedOfSpacesAtBothEnds() {
        assertEquals(Optional.of("stay  here"), AskRule.words("  stay  here   "));
        assertEquals(Optional.of("come"), AskRule.words("come"));
    }

    @Test
    void nothingButSpacesIsNoWords() {
        assertEquals(Optional.empty(), AskRule.words(""));
        assertEquals(Optional.empty(), AskRule.words("    "));
    }
}
