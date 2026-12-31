package dev.hallonia.spike.paper.workload;

import dev.hallonia.spike.paper.work.Errand;
import java.util.List;
import java.util.Optional;

/**
 * What a caller may do with a companion's work through
 * {@link dev.hallonia.spike.paper.DemoCompanion#workload()}: read it, and tell it {@code drop} or {@code timePassed},
 * or ask it to tell the owner the backlog. Obeying an order, scheduling an errand and going back to what waits are
 * not here: they come through {@link dev.hallonia.spike.paper.DemoCompanion#order},
 * {@link dev.hallonia.spike.paper.DemoCompanion#schedule} and {@link dev.hallonia.spike.paper.DemoCompanion#resume},
 * so a caller cannot reach the work's other parts by this door. Implemented by {@link Workload}.
 */
public interface WorkView {

    boolean hasErrand();

    int waitingJobs();

    /** The errand in hand, if any. */
    Optional<Errand> inHand();

    /** The jobs set aside, oldest first. */
    List<WaitingJob> waiting();

    /** {@code /companion backlog}: tells the owner what waits. */
    void tellBacklog();

    /** {@code /companion drop}: forgets every waiting job. */
    boolean drop();

    /** The event TIME_PASSED: asks the events table what to do. */
    void timePassed();
}
