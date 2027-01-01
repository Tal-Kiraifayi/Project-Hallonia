package dev.hallonia.spike.paper.workload;

import dev.hallonia.spike.core.CompanionEvents;
import dev.hallonia.spike.core.Triage;

/**
 * Where a companion tells what their companion events table and the triage table answered, each time either is asked,
 * for the decision log (the Epic 0 design, S0.2.5, criterion 9): to the loop they are driven by
 * ({@link dev.hallonia.spike.paper.LoopCompanions#tableAnswered},
 * {@link dev.hallonia.spike.paper.LoopCompanions#triaged}). Nothing is decided on the way; which answers write a
 * line is the core's to say ({@link dev.hallonia.spike.core.loop.TableRow}).
 */
public interface TableAnswers {
    /** The events table's answer, as it gave it. */
    void answered(CompanionEvents.Decision answer);

    /** The triage table's answer for a new order (E-06 row 1). */
    void triaged(Triage.Decision answer);
}
