package dev.hallonia.spike.core;

import dev.hallonia.spike.core.Triage.JobInHand;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;

/**
 * The companion events table: what a companion does when something happens to it, as a decision table. Spike
 * E-06, section 5 (accepted by the owner 2026-12-06: "Accept all as proposed"), hit policy First (DMN): the rows
 * are tried in order and the first that matches decides. A new order is weighed by the triage table ({@link Triage})
 * through row 1. Rows 3a and 5a are Hallonia's own, written down from how the companion behaved before the table.
 *
 * <p>Rows 1 to 6, 13 and the fallback of row 14 are here. Row 7 (pack full while gathering: stop and report the tally)
 * stays in the gathering errands' own stop rules, where it was built; rows 8 to 12 raise no event in Epic 0 (the Epic 0
 * design, section 3).
 *
 * <p>Three answers escalate: "escalate: goal finished" (row 6), "escalate: timer" (row 13) and the fallback, "escalate"
 * (row 14, {@link Decision#NO_ROW}). The table does not know whether an AI is attached or who is asked: that is decided
 * in one place outside it, {@link dev.hallonia.spike.core.loop.Escalation#whoIsAsked}, from the table's answer (the
 * Epic 0 design, S0.2.3).
 *
 * <p>The table takes plain values only. Whether the owner is more than 16 blocks away, and which waiting jobs lie
 * within 16 blocks of the owner, is measured by the caller, which raises the event and fills in the state.
 */
public final class CompanionEvents {
    /** What happened. */
    public enum Event {
        NEW_ORDER,
        /** The owner is more than 16 blocks from the companion, or in another world. Raised only with an errand in hand. */
        OWNER_FAR,
        /**
         * The errand in hand has just ended; asked again on each idle tick after it while jobs wait to be worked off,
         * as the owner's place, and so which of rows 5 and 5a matches, can change from tick to tick. A
         * {@code /companion resume} with no job near the owner starts that asking too, with no errand ended.
         */
        ERRAND_ENDED,
        /** The interval of open point e has run out with no event delivered to the AI (row 13). */
        TIME_PASSED
    }

    /** What waits on the backlog, as seen from where the owner is. */
    public enum Waiting {
        NOTHING,
        /** At least one waiting job lies within 16 blocks of the owner. */
        ONE_NEAR_OWNER,
        /** Jobs wait, and none of them lies within 16 blocks of the owner. */
        ONLY_OUT_OF_RANGE
    }

    /**
     * The companion's state when the event comes.
     *
     * @param job the job in hand, as the triage table sees it
     * @param backlogHasRoom true while the backlog can take one more job (it holds at most {@link Backlog#MOST_WAITING})
     * @param nextErrandWaits true if a new errand waits for the piece of work in hand to be finished
     * @param waiting what waits on the backlog
     */
    public record State(JobInHand job, boolean backlogHasRoom, boolean nextErrandWaits, Waiting waiting) {
    }

    /**
     * A table of companion events: what to do about this event in this state. The one table in play is the core's own,
     * {@link #TABLE}; a headless check may give a companion another, to show that the workload acts on whatever its table
     * answers.
     */
    @FunctionalInterface
    public interface Table {
        Decision decide(Event event, State state);
    }

    /** The core's own table, E-06 section 5: {@link #decide}. */
    public static final Table TABLE = CompanionEvents::decide;

    /** What the companion does. */
    public enum Decision {
        /** Weigh the order with the triage table. */
        USE_TRIAGE,
        /** Put the job in hand on the backlog as it is, and any errand waiting for it too, and wait. */
        SET_JOB_ASIDE,
        /** Stop the job in hand for good, whatever the errand's own rules say, telling the owner with the tally. */
        STOP_JOB_FOR_GOOD,
        /**
         * Go on: the errand's own rules decide what the owner's distance means for it. A gathering errand finishes the
         * unit it has begun and then stops; crafting and smelting go on.
         */
        CARRY_ON,
        /** Start the errand that waited for the one that ended. */
        START_NEXT,
        /** Take up the oldest waiting job near the owner, telling the owner once of each one out of range. */
        TAKE_UP_OLDEST_NEAR,
        /** Take up nothing now: wait for the owner to come near a job, telling them once of each one out of range. */
        WAIT_FOR_OWNER_NEAR,
        /** Escalate: "goal finished" (row 6). */
        ESCALATE_GOAL_FINISHED,
        /** Escalate: "timer" (row 13). */
        ESCALATE_TIMER,
        /** No row matches: escalate (row 14). */
        NO_ROW
    }

    private static final Set<JobInHand> ANY_JOB = EnumSet.allOf(JobInHand.class);
    /** A unit that must be finished (a tree cut into, a plot not yet planted): the events treat both alike. */
    private static final Set<JobInHand> UNIT_IN_HAND = EnumSet.of(JobInHand.MID_UNIT, JobInHand.HARVESTED_NOT_PLANTED);
    private static final Set<Waiting> ANY_WAITING = EnumSet.allOf(Waiting.class);
    private static final Set<Boolean> YES = Set.of(true);
    private static final Set<Boolean> NO = Set.of(false);
    private static final Set<Boolean> EITHER = Set.of(true, false);

    /** One row: the event, then a column for each part of the state, holding the values that match. */
    private record Row(Event event, Set<JobInHand> jobs, Set<Boolean> backlogHasRoom, Set<Boolean> nextErrandWaits,
            Set<Waiting> waiting, Decision decision) {
        boolean matches(Event happened, State state) {
            return event == happened && jobs.contains(state.job()) && backlogHasRoom.contains(state.backlogHasRoom())
                    && nextErrandWaits.contains(state.nextErrandWaits()) && waiting.contains(state.waiting());
        }
    }

    /** The table, E-06 section 5, first match wins. No match: {@link Decision#NO_ROW}, row 14. */
    private static final List<Row> ROWS = List.of(
            // 1
            new Row(Event.NEW_ORDER, ANY_JOB, EITHER, EITHER, ANY_WAITING, Decision.USE_TRIAGE),
            // 2: walking away is not an order, but it is the owner's to make (E-06, section 4.2)
            new Row(Event.OWNER_FAR, UNIT_IN_HAND, YES, EITHER, ANY_WAITING, Decision.SET_JOB_ASIDE),
            // 3
            new Row(Event.OWNER_FAR, UNIT_IN_HAND, NO, EITHER, ANY_WAITING, Decision.STOP_JOB_FOR_GOOD),
            // 3a
            new Row(Event.OWNER_FAR, EnumSet.of(JobInHand.NONE, JobInHand.TIDY), EITHER, EITHER, ANY_WAITING,
                    Decision.CARRY_ON),
            // 4: before rows 5 to 6, which do not look at the next errand
            new Row(Event.ERRAND_ENDED, ANY_JOB, EITHER, YES, ANY_WAITING, Decision.START_NEXT),
            // 5
            new Row(Event.ERRAND_ENDED, ANY_JOB, EITHER, EITHER, EnumSet.of(Waiting.ONE_NEAR_OWNER),
                    Decision.TAKE_UP_OLDEST_NEAR),
            // 5a
            new Row(Event.ERRAND_ENDED, ANY_JOB, EITHER, EITHER, EnumSet.of(Waiting.ONLY_OUT_OF_RANGE),
                    Decision.WAIT_FOR_OWNER_NEAR),
            // 6
            new Row(Event.ERRAND_ENDED, ANY_JOB, EITHER, EITHER, EnumSet.of(Waiting.NOTHING), Decision.ESCALATE_GOAL_FINISHED),
            // 13: whatever the companion is doing (the Epic 0 design, S0.2.3: row 13 matches in every state)
            new Row(Event.TIME_PASSED, ANY_JOB, EITHER, EITHER, ANY_WAITING, Decision.ESCALATE_TIMER));

    private CompanionEvents() {
    }

    /**
     * What to do about this event in this state. No side effect, so it may be asked every tick. An event or a state
     * no row knows, including an unknown (null) one, gives {@link Decision#NO_ROW}, never null and never an exception.
     */
    public static Decision decide(Event event, State state) {
        if (event == null || state == null) {
            return Decision.NO_ROW;
        }
        return ROWS.stream()
                .filter(row -> row.matches(event, state))
                .map(Row::decision)
                .findFirst()
                .orElse(Decision.NO_ROW);
    }
}
