package dev.hallonia.spike.paper.workload;

import dev.hallonia.spike.core.CompanionEvents;
import dev.hallonia.spike.core.Triage;
import dev.hallonia.spike.core.loop.EventDetail;

/**
 * Where a companion tells what their companion events table and the triage table answered, each time either is asked,
 * and how each job ended, for the decision log (the Epic 0 design, S0.2.5, criterion 9): to the loop they are driven by
 * ({@link dev.hallonia.spike.paper.LoopCompanions#tableAnswered},
 * {@link dev.hallonia.spike.paper.LoopCompanions#triaged}). Nothing is decided on the way; which answers write a
 * line is the core's to say ({@link dev.hallonia.spike.core.loop.TableRow}).
 */
public interface TableAnswers {
    /** The events table's answer, as it gave it. */
    void answered(CompanionEvents.Decision answer);

    /** The triage table's answer for a new order (E-06 row 1). */
    void triaged(Triage.Decision answer);

    /** As {@link #triaged}, of a new errand the table takes on and the backlog has no room for: it is refused. */
    void triagedAndRefused(Triage.Decision answer);

    /**
     * A job ended by itself, was stopped for a far owner, or was stopped with no place left on the backlog. Not told
     * of one that goes on after a death, whose line names it, nor of one dropped with all its companion's work: a
     * leave's or a fresh start's line says why.
     */
    void jobEnded(EventDetail.GoalFinished how);
}
