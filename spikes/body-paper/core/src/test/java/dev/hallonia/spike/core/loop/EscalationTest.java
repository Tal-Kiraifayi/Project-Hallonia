package dev.hallonia.spike.core.loop;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import dev.hallonia.spike.core.CompanionEvents;
import dev.hallonia.spike.core.CompanionEvents.Decision;
import dev.hallonia.spike.core.CompanionEvents.Event;
import dev.hallonia.spike.core.CompanionEvents.State;
import dev.hallonia.spike.core.CompanionEvents.Waiting;
import dev.hallonia.spike.core.Triage.JobInHand;
import dev.hallonia.spike.core.loop.Escalation.Asked;
import dev.hallonia.spike.core.loop.Escalation.Raised;
import java.util.EnumSet;
import java.util.Set;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.api.Test;

/**
 * Who is asked when the companion events table escalates. Expected values: spike E-06, section 5, rows 6, 13 and 14 and
 * the escalation target ("the AI ... when an AI session drives the bot; the owner, in chat, when none does"); the Epic 0
 * design's open point f2 ("With no AI attached, rows 6 and 13 raise nothing ...; row 14 goes to the owner in chat, as
 * today's ask-the-owner does") and S0.2.3; the loop contract, section 2 (the kinds and their fields).
 */
class EscalationTest {
    /** A gather that reached its count: the field values are the contract's section 2 example and a stop line's words. */
    private static final EventDetail.GoalFinished COUNT_REACHED = new EventDetail.GoalFinished("gather wood",
            EventDetail.ReasonCode.COUNT_REACHED, "they have the logs you asked for", "They picked up 8 logs.");
    private static final Raised ENDED = new Raised.ErrandEnded(COUNT_REACHED);
    private static final Asked NOBODY = new Asked.Nobody();
    /** Rows 6, 13 and 14's answers: the three that escalate. */
    private static final Set<Decision> ESCALATING =
            EnumSet.of(Decision.ESCALATE_GOAL_FINISHED, Decision.ESCALATE_TIMER, Decision.NO_ROW);

    // ---- row 6 ----

    @Test
    void row6WithAnAiAttachedTheAiGetsGoalFinishedWithHowTheErrandEnded() {
        assertEquals(new Asked.TheAi(COUNT_REACHED),
                Escalation.whoIsAsked(Decision.ESCALATE_GOAL_FINISHED, ENDED, Snapshot.State.ALIVE, true));
    }

    /** Open point f2: with no AI attached, row 6 raises nothing and tells the owner nothing new. */
    @Test
    void row6WithNoAiAttachedNobodyIsAsked() {
        assertEquals(NOBODY, Escalation.whoIsAsked(Decision.ESCALATE_GOAL_FINISHED, ENDED, Snapshot.State.ALIVE, false));
    }

    /**
     * The Epic 0 design, S0.2.3 (2026-12-08): with the companion away, row 6 cannot fire. No errand ends by its own tick
     * without a body to work it, so an ending asked about then is not raised, an AI attached or not.
     */
    @Test
    void row6CannotFireWhileTheCompanionIsAway() {
        assertEquals(NOBODY, Escalation.whoIsAsked(Decision.ESCALATE_GOAL_FINISHED, ENDED, Snapshot.State.UNLOADED, true));
    }

    /** "Escalate: goal finished" is the table's answer to an ended errand only: anything else is a caller's mistake. */
    @Test
    void row6AboutSomethingOtherThanAnEndedErrandIsRefused() {
        assertThrows(IllegalArgumentException.class, () -> Escalation.whoIsAsked(
                Decision.ESCALATE_GOAL_FINISHED, Raised.of(Event.TIME_PASSED), Snapshot.State.ALIVE, true));
    }

    /**
     * The table decides, and the routing acts on its answer: whatever the table answers for row 6's state, an ended errand
     * with nothing waiting, the routing does what that answer says and nothing else. Only "escalate: goal finished" gives
     * the AI a goal-finished event; "escalate" gives it a no-row-matches; every other answer asks nobody.
     */
    @ParameterizedTest
    @EnumSource(Decision.class)
    void whateverTheTableAnswersForRow6TheRoutingFollowsIt(Decision answer) {
        Asked expected = switch (answer) {
            case ESCALATE_GOAL_FINISHED -> new Asked.TheAi(COUNT_REACHED);
            case ESCALATE_TIMER -> new Asked.TheAi(new EventDetail.Timer());
            case NO_ROW -> new Asked.TheAi(new EventDetail.NoRowMatches("errand_ended"));
            default -> NOBODY;
        };
        assertEquals(expected, Escalation.whoIsAsked(answer, ENDED, Snapshot.State.ALIVE, true));
    }

    /** The table's own answer for row 6's state is the one the routing gives the AI a goal-finished for. */
    @Test
    void theTablesAnswerForRow6IsWhatGivesTheAiGoalFinished() {
        Decision tables = CompanionEvents.decide(Event.ERRAND_ENDED, new State(JobInHand.NONE, true, false, Waiting.NOTHING));
        assertEquals(new Asked.TheAi(COUNT_REACHED), Escalation.whoIsAsked(tables, ENDED, Snapshot.State.ALIVE, true));
    }

    // ---- row 13 ----

    @Test
    void row13WithAnAiAttachedTheAiGetsATimer() {
        assertEquals(new Asked.TheAi(new EventDetail.Timer()),
                Escalation.whoIsAsked(Decision.ESCALATE_TIMER, Raised.of(Event.TIME_PASSED), Snapshot.State.ALIVE, true));
    }

    /** Open point f2: with no AI attached, row 13 raises nothing and tells the owner nothing new. */
    @Test
    void row13WithNoAiAttachedNobodyIsAsked() {
        assertEquals(NOBODY,
                Escalation.whoIsAsked(Decision.ESCALATE_TIMER, Raised.of(Event.TIME_PASSED), Snapshot.State.ALIVE, false));
    }

    /** The Epic 0 design, S0.2.3 (2026-12-08): with the companion away, row 13's timer still runs and its event is made. */
    @Test
    void row13StillGivesTheAiATimerWhileTheCompanionIsAway() {
        assertEquals(new Asked.TheAi(new EventDetail.Timer()),
                Escalation.whoIsAsked(Decision.ESCALATE_TIMER, Raised.of(Event.TIME_PASSED), Snapshot.State.UNLOADED, true));
    }

    // ---- row 14 ----

    /**
     * S0.2.3, criterion 3: an event no row matches is escalated, never dropped. The event is one made for the test, which
     * the table has no row and no name for; its {@code what} is the name the game gives it.
     */
    @Test
    void row14AnEventMadeForTheTestThatNoRowMatchesGoesToTheAi() {
        Decision tables = CompanionEvents.decide(null, new State(JobInHand.NONE, true, false, Waiting.NOTHING));
        assertEquals(new Asked.TheAi(new EventDetail.NoRowMatches("made_for_the_test")),
                Escalation.whoIsAsked(tables, new Raised.Named("made_for_the_test"), Snapshot.State.ALIVE, true));
    }

    /** With no AI attached, an event no row matches that is not an order: the server's log line only, as today. */
    @Test
    void row14WithNoAiAttachedAnEventThatIsNotAnOrderGoesToTheServersLogOnly() {
        assertEquals(new Asked.TheServerLog("owner_far"),
                Escalation.whoIsAsked(Decision.NO_ROW, Raised.of(Event.OWNER_FAR), Snapshot.State.ALIVE, false));
        assertEquals(new Asked.TheServerLog("made_for_the_test"),
                Escalation.whoIsAsked(Decision.NO_ROW, new Raised.Named("made_for_the_test"), Snapshot.State.ALIVE, false));
    }

    /** With no AI attached, an order word the table cannot weigh: the owner in chat, with today's line for that word. */
    @Test
    void row14WithNoAiAttachedATypedOrderTheTableCannotWeighGoesToTheOwner() {
        assertEquals(new Asked.TheOwner("craft"),
                Escalation.whoIsAsked(Decision.NO_ROW, new Raised.TypedOrder("craft"), Snapshot.State.ALIVE, false));
    }

    /**
     * With an AI attached, an order word the owner typed that the table cannot weigh goes to the AI as no-row-matches,
     * named by its event, a new order; the owner is told nothing (E-06's escalation target).
     */
    @Test
    void row14WithAnAiAttachedATypedOrderTheTableCannotWeighGoesToTheAi() {
        assertEquals(new Asked.TheAi(new EventDetail.NoRowMatches("new_order")),
                Escalation.whoIsAsked(Decision.NO_ROW, new Raised.TypedOrder("craft"), Snapshot.State.ALIVE, true));
    }

    // ---- every other answer ----

    /** Rows 1 to 5a decide what the companion does; none of their answers asks anyone, an AI attached or not. */
    @ParameterizedTest
    @EnumSource(Decision.class)
    void anAnswerThatDoesNotEscalateAsksNobody(Decision answer) {
        if (ESCALATING.contains(answer)) {
            return;
        }
        for (boolean attached : new boolean[] {true, false}) {
            assertEquals(NOBODY, Escalation.whoIsAsked(answer, Raised.of(Event.OWNER_FAR), Snapshot.State.ALIVE, attached));
        }
    }

    @Test
    void theRaisedEventsNamesAreTheTablesInLowerCase() {
        assertEquals("owner_far", Raised.of(Event.OWNER_FAR).what());
        assertEquals("time_passed", Raised.of(Event.TIME_PASSED).what());
        assertEquals("errand_ended", ENDED.what());
        assertEquals("new_order", new Raised.TypedOrder("gather").what());
    }
}
