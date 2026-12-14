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
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

/**
 * Who is asked when the companion events table escalates. Expected values: spike E-06, section 5, rows 6, 13 and 14 and
 * the escalation target ("the AI, as an event through the wait tool, when an AI session drives the bot; the owner, in
 * chat, when none does"); the Epic 0 design's open point f2 ("With no AI attached, rows 6 and 13 raise nothing ...; row
 * 14 goes to the owner in chat, as today's ask-the-owner does"), its decision 28, extended to rows 6, 13 and 14 by the
 * Epic 0 design's S0.2.3 (Proposed): a companion the calls do not act on has no AI; and S0.2.3; the loop contract,
 * section 2 (the kinds and their fields). "Driven" is an AI attached and this companion the one the calls act on
 * ({@link Loop#drives}).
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
    void row6WithAnAiDrivingTheCompanionTheAiGetsGoalFinishedWithHowTheErrandEnded() {
        assertEquals(new Asked.TheAi(COUNT_REACHED), Escalation.whoIsAsked(Decision.ESCALATE_GOAL_FINISHED, ENDED, true));
    }

    /**
     * Open point f2, and decision 28, extended to rows 6, 13 and 14 by the Epic 0 design's S0.2.3 (Proposed), for a
     * companion the calls do not act on: row 6 raises nothing, tells nothing new.
     */
    @Test
    void row6WithNoAiDrivingTheCompanionNobodyIsAsked() {
        assertEquals(NOBODY, Escalation.whoIsAsked(Decision.ESCALATE_GOAL_FINISHED, ENDED, false));
    }

    /** "Escalate: goal finished" is the table's answer to an ended errand only: anything else is a caller's mistake. */
    @Test
    void row6AboutSomethingOtherThanAnEndedErrandIsRefused() {
        assertThrows(IllegalArgumentException.class,
                () -> Escalation.whoIsAsked(Decision.ESCALATE_GOAL_FINISHED, Raised.of(Event.TIME_PASSED), true));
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
            case NO_ROW -> new Asked.TheAi(new EventDetail.NoRowMatches("errand_ended", new Escalation.Asked.Nobody()));
            default -> NOBODY;
        };
        assertEquals(expected, Escalation.whoIsAsked(answer, ENDED, true));
    }

    /** The table's own answer for row 6's state is the one the routing gives the AI a goal-finished for. */
    @Test
    void theTablesAnswerForRow6IsWhatGivesTheAiGoalFinished() {
        Decision tables = CompanionEvents.decide(Event.ERRAND_ENDED, new State(JobInHand.NONE, true, false, Waiting.NOTHING));
        assertEquals(new Asked.TheAi(COUNT_REACHED), Escalation.whoIsAsked(tables, ENDED, true));
    }

    // ---- row 13 ----

    @Test
    void row13WithAnAiDrivingTheCompanionTheAiGetsATimer() {
        assertEquals(new Asked.TheAi(new EventDetail.Timer()),
                Escalation.whoIsAsked(Decision.ESCALATE_TIMER, Raised.of(Event.TIME_PASSED), true));
    }

    /**
     * Open point f2, and decision 28, extended to rows 6, 13 and 14 by the Epic 0 design's S0.2.3 (Proposed): with no
     * AI driving the companion, row 13 raises nothing and tells nothing new.
     */
    @Test
    void row13WithNoAiDrivingTheCompanionNobodyIsAsked() {
        assertEquals(NOBODY, Escalation.whoIsAsked(Decision.ESCALATE_TIMER, Raised.of(Event.TIME_PASSED), false));
    }

    // ---- row 14 ----

    /**
     * S0.2.3, criterion 3: an event no row matches is escalated, never dropped. The event is one made for the test, which
     * the table has no row and no name for; its {@code what} is the name the game gives it.
     */
    @Test
    void row14AnEventMadeForTheTestThatNoRowMatchesGoesToTheAi() {
        Decision tables = CompanionEvents.decide(null, new State(JobInHand.NONE, true, false, Waiting.NOTHING));
        assertEquals(new Asked.TheAi(new EventDetail.NoRowMatches("made_for_the_test", new Escalation.Asked.Nobody())),
                Escalation.whoIsAsked(tables, new Raised.Named("made_for_the_test"), true));
    }

    /**
     * With no AI driving the companion, an event no row matches that is not an order asks nobody: the one line in the
     * server's log, as today, is written where the table is asked, whoever is asked.
     */
    @Test
    void row14WithNoAiDrivingTheCompanionAnEventThatIsNotAnOrderAsksNobody() {
        assertEquals(NOBODY, Escalation.whoIsAsked(Decision.NO_ROW, Raised.of(Event.OWNER_FAR), false));
        assertEquals(NOBODY, Escalation.whoIsAsked(Decision.NO_ROW, new Raised.Named("made_for_the_test"), false));
    }

    /** With no AI driving the companion, an order word the table cannot weigh: the owner in chat, with today's line. */
    @Test
    void row14WithNoAiDrivingTheCompanionATypedOrderTheTableCannotWeighGoesToTheOwner() {
        assertEquals(new Asked.TheOwner("craft"), Escalation.whoIsAsked(Decision.NO_ROW, new Raised.TypedOrder("craft"), false));
    }

    /**
     * With an AI driving the companion, an order word the owner typed that the table cannot weigh goes to the AI as
     * no-row-matches, named by its event, a new order; the owner is told nothing (E-06's escalation target). The event
     * keeps what row 14 would ask with no AI, the owner with today's line, for the AI going before it is delivered
     * (contract N7).
     */
    @Test
    void row14WithAnAiDrivingTheCompanionATypedOrderTheTableCannotWeighGoesToTheAi() {
        assertEquals(new Asked.TheAi(new EventDetail.NoRowMatches("new_order", new Asked.TheOwner("craft"))),
                Escalation.whoIsAsked(Decision.NO_ROW, new Raised.TypedOrder("craft"), true));
    }

    // ---- every other answer ----

    /** Rows 1 to 5a decide what the companion does; none of their answers asks anyone, driven or not. */
    @ParameterizedTest
    @EnumSource(Decision.class)
    void anAnswerThatDoesNotEscalateAsksNobody(Decision answer) {
        if (ESCALATING.contains(answer)) {
            return;
        }
        for (boolean driven : new boolean[] {true, false}) {
            assertEquals(NOBODY, Escalation.whoIsAsked(answer, Raised.of(Event.OWNER_FAR), driven));
        }
    }

    /** {@code what} is the event's name in lower case (the Epic 0 design, S0.2.3), for every event, an ended errand's too. */
    @Test
    void theRaisedEventsNamesAreTheTablesInLowerCase() {
        assertEquals("owner_far", Raised.of(Event.OWNER_FAR).what());
        assertEquals("time_passed", Raised.of(Event.TIME_PASSED).what());
        assertEquals("errand_ended", ENDED.what());
        assertEquals("new_order", new Raised.TypedOrder("gather").what());
    }
}
