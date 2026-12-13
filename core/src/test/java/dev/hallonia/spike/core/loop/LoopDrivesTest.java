package dev.hallonia.spike.core.loop;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.hallonia.spike.core.CompanionEvents.Decision;
import java.time.Duration;
import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * Whether an AI drives a companion: an AI attached (loop contract, section 4) and this companion the one the calls act
 * on (section 1; N2). Spike E-06's escalation target is "the AI ... when an AI session drives the bot; the owner, in
 * chat, when none does", and the Epic 0 design's decision 28, extended to rows 6, 13 and 14 by the Epic 0 design's
 * S0.2.3 (Proposed), treats a companion the calls do not act on as having no AI. The request and the route ask the same
 * question, {@link Loop#drives}. With the {@code owner} setting naming one player, the game's candidates are that
 * player's companion only, as the fake's candidates are set here.
 */
class LoopDrivesTest {
    private static final EventDetail.GoalFinished ENDED = new EventDetail.GoalFinished("gather crops",
            EventDetail.ReasonCode.COUNT_REACHED, "they have harvested the plants you asked for", "They harvested 2 plants.");

    private final FakeGame game = new FakeGame();
    private final Loop loop = new Loop(game, 16, Duration.ofMillis(1), Duration.ofMillis(100));

    private void made(String key) {
        loop.companionMade(key, DecisionLines.Made.JOINED);
    }

    /** What the route does for an ended errand with nothing waiting: asks who, and raises for the AI if it is asked. */
    private void errandEndedFor(String key) {
        if (Escalation.whoIsAsked(Decision.ESCALATE_GOAL_FINISHED, new Escalation.Raised.ErrandEnded(ENDED), loop.drives(key))
                instanceof Escalation.Asked.TheAi ai) {
            loop.raise(key, ai.event());
        }
    }

    @Test
    void withNoAiAttachedNoCompanionIsDriven() {
        game.candidates.add("owner-a");
        made("owner-a");
        assertFalse(loop.drives("owner-a"));
    }

    @Test
    void withAnAiAttachedTheOneCandidateIsDriven() {
        game.candidates.add("owner-a");
        made("owner-a");
        loop.waitForEvent();
        assertTrue(loop.drives("owner-a"));
        assertFalse(loop.drives("nobody"));
    }

    /** Two companions and no owner setting: both are candidates, so the calls act on neither and neither is asked. */
    @Test
    void twoCompanionsWithNoOwnerSettingNeitherIsAsked() {
        game.candidates.addAll(List.of("owner-a", "owner-b"));
        made("owner-a");
        made("owner-b");
        loop.waitForEvent();
        assertFalse(loop.drives("owner-a"));
        assertFalse(loop.drives("owner-b"));
        errandEndedFor("owner-a");
        errandEndedFor("owner-b");
        assertEquals(List.of(), loop.queued("owner-a"));
        assertEquals(List.of(), loop.queued("owner-b"));
    }

    /** The owner setting names one: only that one's goal_finished is queued. */
    @Test
    void theOwnerSettingNamesOneOnlyThatOnesGoalFinishedIsQueued() {
        game.candidates.add("owner-a");
        made("owner-a");
        made("owner-b");
        loop.waitForEvent();
        errandEndedFor("owner-a");
        errandEndedFor("owner-b");
        assertEquals(List.of(EventKind.GOAL_FINISHED), loop.queued("owner-a").stream().map(QueuedEvent::kind).toList());
        assertEquals(List.of(), loop.queued("owner-b"));
    }
}
