package dev.hallonia.spike.paper;

import java.util.List;
import java.util.Optional;

/**
 * What a caller may do with a companion's work through {@link DemoCompanion#workload()}: read it, and tell it
 * {@code resume}, {@code drop} or {@code timePassed}, or ask it to tell the owner the backlog. Obeying an order and
 * scheduling an errand are not here: they come through {@link DemoCompanion#order} and
 * {@link DemoCompanion#schedule}, so a caller cannot reach the work's other parts by this door. Implemented by
 * {@link Workload}.
 */
interface WorkView {

    boolean hasErrand();

    int waitingJobs();

    /** The errand in hand, if any. */
    Optional<Errand> inHand();

    /** The jobs set aside, oldest first. */
    List<WaitingJob> waiting();

    /** {@code /companion resume}: back to the waiting jobs. */
    WorkOutcome resume();

    /** {@code /companion backlog}: tells the owner what waits. */
    void tellBacklog();

    /** {@code /companion drop}: forgets every waiting job. */
    boolean drop();

    /** The event TIME_PASSED: asks the events table what to do. */
    void timePassed();
}
