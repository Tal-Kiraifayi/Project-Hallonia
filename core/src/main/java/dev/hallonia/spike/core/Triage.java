package dev.hallonia.spike.core;

import java.util.EnumMap;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;

/**
 * How a companion weighs a new order against the job in hand: the Eisenhower matrix (urgent and important),
 * as a decision table. Hallonia's own rule, from the owner's way of playing (2026-12-05): "If interrupted, they
 * would use Eisenhower matrix style triage until all backlog hanging tasks are cleared." What it sets aside
 * waits on a {@link Backlog}.
 *
 * <p>Both tables are data, in this class only: which quadrant each order word is in, and what to do for each
 * quadrant and job in hand. A case the table does not cover is never guessed at: the answer is to ask the
 * owner (functional escalation). Which orders count as urgent is the owner's to change.
 */
public final class Triage {
    /** The four quadrants of the Eisenhower matrix, by their usual names. */
    public enum Quadrant {
        /** Urgent and important. */
        DO,
        /** Important, not urgent. */
        SCHEDULE,
        /** Urgent, not important. */
        DELEGATE,
        /** Neither. */
        DELETE
    }

    /** The job in hand when the order comes. */
    public enum JobInHand {
        NONE,
        /** It can be put down now without leaving a mess. */
        TIDY,
        /**
         * Putting it down now would leave something the house rules say must be finished: a tree cut into and
         * not yet down and replanted.
         */
        MID_UNIT,
        /** A crop harvested and its seed not yet planted back: the plot is bare until it is (heuristic F2). */
        HARVESTED_NOT_PLANTED
    }

    /** What the companion does with the new order. */
    public enum Decision {
        OBEY_NOW,
        /** Obey now, and put the job in hand on the backlog at once, as it is. */
        OBEY_NOW_SHELVING_JOB,
        START_NOW,
        /** Start the new errand now, and put the job in hand on the backlog. */
        START_NOW_SHELVING_JOB,
        /** The job in hand finishes its unit, then goes on the backlog, then the new errand starts. */
        FINISH_UNIT_THEN_START,
        /** The order waits until the step in hand is over, then is obeyed as {@link #OBEY_NOW_SHELVING_JOB} is. */
        OBEY_AFTER_STEP,
        /** Do nothing, and tell the owner it does not know how to weigh that order. */
        ASK_OWNER
    }

    /** Each order word that the companion knows how to weigh. Nothing is in Delegate or Delete yet. */
    private static final Map<TypedWord, Quadrant> QUADRANT_OF_ORDER = new EnumMap<>(Map.of(
            TypedWord.FOLLOW, Quadrant.DO,
            TypedWord.HOLD, Quadrant.DO,
            TypedWord.GATHER, Quadrant.SCHEDULE,
            TypedWord.CRAFT, Quadrant.SCHEDULE,
            TypedWord.SMELT, Quadrant.SCHEDULE));

    private record Row(Quadrant quadrant, Set<JobInHand> jobs, Decision decision) {
    }

    /** The decision table, first match wins. No match: {@link Decision#ASK_OWNER}. */
    private static final List<Row> TABLE = List.of(
            new Row(Quadrant.DO, EnumSet.of(JobInHand.NONE), Decision.OBEY_NOW),
            new Row(Quadrant.DO, EnumSet.of(JobInHand.TIDY, JobInHand.MID_UNIT), Decision.OBEY_NOW_SHELVING_JOB),
            new Row(Quadrant.DO, EnumSet.of(JobInHand.HARVESTED_NOT_PLANTED), Decision.OBEY_AFTER_STEP),
            new Row(Quadrant.SCHEDULE, EnumSet.of(JobInHand.NONE), Decision.START_NOW),
            new Row(Quadrant.SCHEDULE, EnumSet.of(JobInHand.TIDY), Decision.START_NOW_SHELVING_JOB),
            new Row(Quadrant.SCHEDULE, EnumSet.of(JobInHand.MID_UNIT, JobInHand.HARVESTED_NOT_PLANTED),
                    Decision.FINISH_UNIT_THEN_START));

    private Triage() {
    }

    /** The quadrant of an order word, or empty for a word nobody has placed. */
    public static Optional<Quadrant> quadrantOf(String orderWord) {
        return TypedWord.of(Objects.requireNonNull(orderWord)).map(QUADRANT_OF_ORDER::get);
    }

    /** What to do with an order given by this word while this job is in hand. */
    public static Decision decide(String orderWord, JobInHand job) {
        return quadrantOf(orderWord).map(quadrant -> decide(quadrant, job)).orElse(Decision.ASK_OWNER);
    }

    public static Decision decide(Quadrant quadrant, JobInHand job) {
        return TABLE.stream()
                .filter(row -> row.quadrant() == quadrant && row.jobs().contains(job))
                .map(Row::decision)
                .findFirst()
                .orElse(Decision.ASK_OWNER);
    }
}
