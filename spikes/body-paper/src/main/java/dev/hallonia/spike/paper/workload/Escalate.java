package dev.hallonia.spike.paper.workload;

import dev.hallonia.spike.core.CompanionEvents;
import dev.hallonia.spike.core.loop.Escalation;

/**
 * Where a companion hands what the companion events table escalated, with the table's answer as it gave it: to the one
 * route that says who is asked ({@link dev.hallonia.spike.paper.LoopCompanions#escalated}).
 * Nothing is decided on the way.
 */
@FunctionalInterface
public interface Escalate {
    void escalated(CompanionEvents.Decision decision, Escalation.Raised raised);
}
