package dev.hallonia.spike.core.loop;

import dev.hallonia.spike.core.CompanionEvents;
import dev.hallonia.spike.core.Triage;
import java.util.Locale;
import java.util.Optional;

/**
 * A {@code table_row} line's two fields (loop contract, section 5): the row of the companion events table that decided,
 * and its decision. Which rows write one is named here, in one place, as the Epic 0 design's S0.2.5, criterion 9 asks:
 * one line for a decision that changes what the companion does, where that decision is carried out, never one a tick.
 *
 * <table>
 *   <caption>Rows of spike E-06, section 5, and their lines</caption>
 *   <tr><th>Row</th><th>Line</th><th>Why</th></tr>
 *   <tr><td>1</td><td>One for each order weighed, typed or the AI's, with the triage table's answer as the decision
 *       ({@link #triaged}); of a typed follow or hold none while its owner's orders are only counted
 *       ({@link TypedOrderPace}), and of their orders refused with no room on the backlog so many a minute, the rest
 *       counted in one</td><td>The order is carried out by that answer</td></tr>
 *   <tr><td>2</td><td>One when the job is set aside for a far owner</td><td>Carried out by the workload on that
 *       answer, in the same tick</td></tr>
 *   <tr><td>3</td><td>None yet</td><td>One {@code stop_job_for_good} line, when the job has stopped, is Proposed. The
 *       job is stopped on the table's answer since issue 122; before, the errand stopped it whatever the table
 *       answered</td></tr>
 *   <tr><td>3a</td><td>None</td><td>Asked on every tick the owner is far (criterion 9)</td></tr>
 *   <tr><td>4</td><td>One each time the next errand is started</td><td>Carried out by the workload on that answer,
 *       in the same tick</td></tr>
 *   <tr><td>5, 5a</td><td>None</td><td>Carried out on the idle ticks that follow, each of which asks the table again,
 *       as the owner may have moved: a line for each answer would be one a tick</td></tr>
 *   <tr><td>6, 13</td><td>None</td><td>With an AI driving the companion, their decision is the {@code event_made}
 *       line, of tier 1; with none, they do nothing</td></tr>
 *   <tr><td>14</td><td>With an AI driving the companion, none: the {@code event_made} line. With none, one when an
 *       order word the tables cannot weigh goes to the owner ({@link #ASK_OWNER})</td><td>The Epic 0 design, S0.2.5,
 *       criterion 9 as designed. With no AI and any other event, row 14 asks nobody, and its line waits on the
 *       contract's list of decision words</td></tr>
 *   <tr><td>7, and rows not yet in the table</td><td>None</td><td>Not rows of the table in code</td></tr>
 * </table>
 */
public record TableRow(String row, String decision) {
    /**
     * Row 14 with no AI driving the companion, for an order word the tables cannot weigh: the owner is asked in chat.
     */
    public static final TableRow ASK_OWNER = new TableRow("14", "ask_owner");

    /**
     * The line for this answer of the companion events table, or none: rows 2 and 4 only. Row 1's line carries the
     * triage table's answer instead ({@link #triaged}); every other row writes none (the table above).
     */
    public static Optional<TableRow> of(CompanionEvents.Decision answer) {
        return switch (answer) {
            case SET_JOB_ASIDE -> Optional.of(new TableRow("2", word(answer)));
            case START_NEXT -> Optional.of(new TableRow("4", word(answer)));
            case USE_TRIAGE, STOP_JOB_FOR_GOOD, CARRY_ON, TAKE_UP_OLDEST_NEAR, WAIT_FOR_OWNER_NEAR,
                 ESCALATE_GOAL_FINISHED, ESCALATE_TIMER, NO_ROW -> Optional.empty();
        };
    }

    /** Row 1: a new order weighed by the triage table, with its answer as the decision. */
    public static TableRow triaged(Triage.Decision answer) {
        return new TableRow("1", word(answer));
    }

    /** The answers for a follow or hold, which give no job. */
    static boolean isObeyed(Triage.Decision answer) {
        return switch (answer) {
            case OBEY_NOW, OBEY_NOW_SHELVING_JOB, OBEY_AFTER_STEP -> true;
            case START_NOW, START_NOW_SHELVING_JOB, FINISH_UNIT_THEN_START, ASK_OWNER -> false;
        };
    }

    private static String word(Enum<?> answer) {
        return answer.name().toLowerCase(Locale.ROOT);
    }
}
