package dev.hallonia.spike.paper;

import static org.junit.jupiter.api.Assertions.assertEquals;

import dev.hallonia.spike.core.Presence;
import dev.hallonia.spike.core.loop.AskRule;
import java.util.UUID;
import org.junit.jupiter.api.Test;

/** What a request to a companion with no AI attached comes to, through the game side's own instance. */
class LoopCompanionsTest {
    private static final UUID OWNER = new UUID(0L, 1L);

    /**
     * LoopCompanions.java:23-25, "a request gets the checks before it, and then the line of open point a2", with the
     * checks' order at AskRule.java:57-58, "no words, away, not arrived, not the one driven, no AI attached", and
     * :58-59, "A companion here and one dead in the return are answered alike". Catches a check moved ahead of an
     * earlier one.
     */
    @Test
    void withNoAiAttachedTheChecksComeInTheWrittenOrder() {
        LoopCompanions none = LoopCompanions.NONE;

        assertEquals(AskRule.Answer.USAGE_LINE, none.ask(OWNER, "   ", Presence.AWAY));
        assertEquals(AskRule.Answer.TOO_FAR_AWAY, none.ask(OWNER, "build a house", Presence.AWAY));
        assertEquals(AskRule.Answer.WAITING_LINE, none.ask(OWNER, "build a house", Presence.NOT_ARRIVED));
        assertEquals(AskRule.Answer.NO_AI_ATTACHED, none.ask(OWNER, "build a house", Presence.HERE));
        assertEquals(AskRule.Answer.NO_AI_ATTACHED, none.ask(OWNER, "build a house", Presence.DEAD));
    }
}
