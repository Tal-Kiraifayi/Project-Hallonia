package dev.hallonia.spike.core;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;

import dev.hallonia.spike.core.CompanionEvents.Decision;
import dev.hallonia.spike.core.CompanionEvents.Event;
import dev.hallonia.spike.core.CompanionEvents.State;
import dev.hallonia.spike.core.CompanionEvents.Waiting;
import dev.hallonia.spike.core.Triage.JobInHand;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * Expectations: the companion events table as spike E-06, section 5 gives it, hit policy First. One test per row
 * (1, 2, 3, 3a, 4, 5, 5a, 6, 13), a walk over every event and state the companion can raise, and the case that matches
 * no row (row 14). "Owner more than 16 blocks away" is the event OWNER_FAR itself; that the owner within 16 blocks raises no event is the adapter's, not the table's.
 */
class CompanionEventsTest {
    /** Every state there is: each job in hand, backlog room or not, a next errand or not, each kind of waiting. */
    private static List<State> everyState() {
        List<State> states = new ArrayList<>();
        for (JobInHand job : JobInHand.values()) {
            for (boolean room : new boolean[] {true, false}) {
                for (boolean next : new boolean[] {true, false}) {
                    for (Waiting waiting : Waiting.values()) {
                        states.add(new State(job, room, next, waiting));
                    }
                }
            }
        }
        return states;
    }

    private static List<State> statesWhere(JobInHand job, Boolean room, Boolean next, Waiting waiting) {
        return everyState().stream()
                .filter(state -> job == null || state.job() == job)
                .filter(state -> room == null || state.backlogHasRoom() == room)
                .filter(state -> next == null || state.nextErrandWaits() == next)
                .filter(state -> waiting == null || state.waiting() == waiting)
                .toList();
    }

    @Test
    void row1ANewOrderIsWeighedByTheTriageTableWhateverTheState() {
        for (State state : everyState()) {
            assertEquals(Decision.USE_TRIAGE, CompanionEvents.decide(Event.NEW_ORDER, state), state.toString());
        }
    }

    /** E-06, section 5, row 2: owner more than 16 blocks away, job mid-unit, backlog has room. */
    @Test
    void row2OwnerFarMidUnitWithRoomOnTheBacklogSetsTheJobAside() {
        for (State state : statesWhere(JobInHand.MID_UNIT, true, null, null)) {
            assertEquals(Decision.SET_JOB_ASIDE, CompanionEvents.decide(Event.OWNER_FAR, state), state.toString());
        }
    }

    /** E-06, section 5, row 3: as row 2, but the backlog is full (8 jobs, {@link Backlog#MOST_WAITING}). */
    @Test
    void row3OwnerFarMidUnitWithTheBacklogFullStopsTheJobForGood() {
        for (State state : statesWhere(JobInHand.MID_UNIT, false, null, null)) {
            assertEquals(Decision.STOP_JOB_FOR_GOOD, CompanionEvents.decide(Event.OWNER_FAR, state), state.toString());
        }
    }

    /** E-06, section 5, row 3a: with the job not mid-unit, rows 2 and 3 do not match; row 3a does. */
    @Test
    void row3aOwnerFarWithTheJobNotMidUnitCarriesOnAndTheErrandsOwnRuleDecides() {
        for (JobInHand job : List.of(JobInHand.TIDY, JobInHand.NONE)) {
            for (State state : statesWhere(job, null, null, null)) {
                Decision decision = CompanionEvents.decide(Event.OWNER_FAR, state);
                assertNotEquals(Decision.SET_JOB_ASIDE, decision, state.toString());
                assertNotEquals(Decision.STOP_JOB_FOR_GOOD, decision, state.toString());
                assertEquals(Decision.CARRY_ON, decision, state.toString());
            }
        }
    }

    /** A plot harvested and not planted gets the answers of a tree cut into, in every event and state. */
    @Test
    void aPlotHarvestedAndNotPlantedGetsTheAnswersOfMidUnitInEveryEvent() {
        for (Event event : Event.values()) {
            for (State state : statesWhere(JobInHand.MID_UNIT, null, null, null)) {
                State plot = new State(JobInHand.HARVESTED_NOT_PLANTED, state.backlogHasRoom(), state.nextErrandWaits(),
                        state.waiting());
                assertEquals(CompanionEvents.decide(event, state), CompanionEvents.decide(event, plot),
                        event + " " + plot);
            }
        }
    }

    /** First match: a next errand that waits is started before anything on the backlog is looked at. */
    @Test
    void row4AnErrandEndedWithANextErrandWaitingStartsIt() {
        for (State state : statesWhere(null, null, true, null)) {
            assertEquals(Decision.START_NEXT, CompanionEvents.decide(Event.ERRAND_ENDED, state), state.toString());
        }
    }

    @Test
    void row5AnErrandEndedWithAJobWaitingNearTheOwnerTakesUpTheOldestNear() {
        for (State state : statesWhere(null, null, false, Waiting.ONE_NEAR_OWNER)) {
            assertEquals(Decision.TAKE_UP_OLDEST_NEAR, CompanionEvents.decide(Event.ERRAND_ENDED, state), state.toString());
        }
    }

    @Test
    void row5aAnErrandEndedWithJobsWaitingOnlyOutOfRangeWaitsForTheOwnerToComeNear() {
        for (State state : statesWhere(null, null, false, Waiting.ONLY_OUT_OF_RANGE)) {
            assertEquals(Decision.WAIT_FOR_OWNER_NEAR, CompanionEvents.decide(Event.ERRAND_ENDED, state), state.toString());
        }
    }

    /** E-06, section 5, row 6: an errand ended and nothing waits (no next errand, an empty backlog). */
    @Test
    void row6AnErrandEndedWithNothingWaitingEscalatesGoalFinished() {
        for (State state : statesWhere(null, null, false, Waiting.NOTHING)) {
            assertEquals(Decision.ESCALATE_GOAL_FINISHED, CompanionEvents.decide(Event.ERRAND_ENDED, state), state.toString());
        }
    }

    /** E-06, section 5, row 13: time passed with no event for the interval, whatever the companion's state. */
    @Test
    void row13TimePassedEscalatesTimerInEveryState() {
        for (State state : everyState()) {
            assertEquals(Decision.ESCALATE_TIMER, CompanionEvents.decide(Event.TIME_PASSED, state), state.toString());
        }
    }

    /** The table the workload is given in play, {@link CompanionEvents#TABLE}, is this table: the same answer everywhere. */
    @Test
    void theCoresNamedTableAnswersAsTheTableItself() {
        for (Event event : Event.values()) {
            for (State state : everyState()) {
                assertEquals(CompanionEvents.decide(event, state), CompanionEvents.TABLE.decide(event, state), event + " " + state);
            }
        }
    }

    /** Every case the companion raises meets a row. OWNER_FAR is raised only with an errand in hand. */
    @Test
    void everyEventInEveryStateTheCompanionCanRaiseMatchesARow() {
        List<String> unmatched = new ArrayList<>();
        for (Event event : Event.values()) {
            for (State state : everyState()) {
                boolean raised = !(event == Event.OWNER_FAR && state.job() == JobInHand.NONE);
                if (raised && CompanionEvents.decide(event, state) == Decision.NO_ROW) {
                    unmatched.add(event + " " + state);
                }
            }
        }
        assertEquals(List.of(), unmatched);
    }

    /**
     * Row 14: an event or a state no row knows gets NO_ROW, never null and never an exception. The event made for the test
     * (S0.2.3, criterion 3) is one the table has no name for, given as null.
     */
    @Test
    void row14NoMatchIsNoRow() {
        State any = new State(JobInHand.MID_UNIT, true, false, Waiting.ONE_NEAR_OWNER);
        assertEquals(Decision.NO_ROW, CompanionEvents.decide(null, any));
        for (Event event : Event.values()) {
            assertEquals(Decision.NO_ROW, CompanionEvents.decide(event, null), event.toString());
        }
        assertEquals(Decision.NO_ROW, CompanionEvents.decide(Event.OWNER_FAR, new State(null, true, false, Waiting.NOTHING)));
        assertEquals(Decision.NO_ROW, CompanionEvents.decide(Event.ERRAND_ENDED, new State(JobInHand.NONE, true, false, null)));
    }
}
