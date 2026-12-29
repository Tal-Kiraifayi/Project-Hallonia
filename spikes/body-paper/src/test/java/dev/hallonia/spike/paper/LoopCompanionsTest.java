package dev.hallonia.spike.paper;

import static org.junit.jupiter.api.Assertions.assertEquals;

import dev.hallonia.spike.core.CompanionEvents;
import dev.hallonia.spike.core.Presence;
import dev.hallonia.spike.core.Triage;
import dev.hallonia.spike.core.loop.AskRule;
import dev.hallonia.spike.core.loop.DecisionLines;
import dev.hallonia.spike.core.loop.Escalation;
import dev.hallonia.spike.core.loop.Outcome;
import dev.hallonia.spike.core.loop.TypedOrder;
import dev.hallonia.spike.paper.owner.Owner;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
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

    /**
     * LoopCompanions.java:103-104, "a word that changes what the companion does raises its version when taken on",
     * with {@code craft} on TypedWords' list of such words (core TypedWords.java:23). Catches an order taken on
     * that is not passed to {@code typedOrderApplied}, and one passed with another order or for another owner.
     */
    @Test
    void anOrderTakenOnWithAWordThatRaisesTheVersionIsAppliedOnce() {
        RecordingLoop loop = new RecordingLoop();
        TypedOrder craft = TypedOrder.of("craft", Outcome.DONE);

        loop.ownerOrdered(OWNER, Optional.of(craft));

        assertEquals(List.of(craft), loop.applied);
        assertEquals(List.of(OWNER), loop.appliedFor);
    }

    /**
     * core TypedWords.java:8, "the ones that change what the companion does. 'The others do not.'", with
     * {@code backlog} on the list of the others (core TypedWords.java:34), and LoopCompanions.java:103-104 as above.
     * Catches a word that does not raise the version, taken on, that is applied all the same. The control is
     * {@code craft}, applied in the test above.
     */
    @Test
    void anOrderTakenOnWithAWordThatLeavesTheVersionIsNotApplied() {
        RecordingLoop loop = new RecordingLoop();

        loop.ownerOrdered(OWNER, Optional.of(TypedOrder.of("backlog", Outcome.DONE)));

        assertEquals(List.of(), loop.applied);
    }

    /** A loop that writes down each order it is told was applied, and for whom; the rest of it does nothing. */
    private static final class RecordingLoop implements LoopCompanions {
        private final List<TypedOrder> applied = new ArrayList<>();
        private final List<UUID> appliedFor = new ArrayList<>();

        @Override
        public void typedOrderApplied(UUID ownerId, TypedOrder order) {
            appliedFor.add(ownerId);
            applied.add(order);
        }

        @Override
        public void made(UUID ownerId, String ownerName, DemoCompanion companion, Owner owner,
                         DecisionLines.Made why) {
        }

        @Override
        public void ended(UUID ownerId, DecisionLines.Ended why) {
        }

        @Override
        public AskRule.Answer ask(UUID ownerId, String typedWords, Presence presence) {
            return AskRule.Answer.NO_AI_ATTACHED;
        }

        @Override
        public void escalated(DemoCompanion companion, CompanionEvents.Decision decision, Escalation.Raised raised) {
        }

        @Override
        public void tableAnswered(DemoCompanion companion, CompanionEvents.Decision answer) {
        }

        @Override
        public void triaged(DemoCompanion companion, Triage.Decision answer) {
        }
    }
}
