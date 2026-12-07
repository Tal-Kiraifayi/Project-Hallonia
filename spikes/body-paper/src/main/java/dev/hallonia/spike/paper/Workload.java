package dev.hallonia.spike.paper;

import dev.hallonia.spike.core.Backlog;
import dev.hallonia.spike.core.CompanionEvents;
import dev.hallonia.spike.core.CompanionEvents.Event;
import dev.hallonia.spike.core.CompanionEvents.Waiting;
import dev.hallonia.spike.core.Triage;
import dev.hallonia.spike.core.Triage.Decision;
import dev.hallonia.spike.core.Triage.JobInHand;
import dev.hallonia.spike.core.loop.Effect;
import dev.hallonia.spike.core.loop.Outcome;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.function.Consumer;
import java.util.function.Function;

/**
 * Everything a companion has been asked to do and has not done: the errand in hand, a new errand waiting for
 * the piece of work in hand to be finished, and the backlog of errands set aside. This raises the companion's
 * events (a new order, its owner more than 16 blocks away, an errand ended), asks the companion events table
 * ({@link CompanionEvents}, E-06 section 5) what to do, and carries out the answer. Not every row drives what the
 * companion does yet:
 * <ul>
 *   <li>Rows 1, 2 and 4 are decided by the table and carried out here: a new order goes to the triage table
 *       ({@link Triage}), which weighs it against the job in hand; the owner walking off in the middle of a tree or a
 *       plot sets the job aside as it is, like a follow order, and nothing takes it up again by itself; when an errand
 *       ends, the errand waiting for it starts.</li>
 *   <li>Rows 3 and 3a are carried out by the gathering errands' own owner-far stop, which ends the errand with its
 *       stop line and tally; here the errand's tick simply runs.</li>
 *   <li>Rows 5 and 5a are carried out by the idle ticks ({@link #idle}), once an errand has ended: the oldest waiting
 *       job near the owner is taken up, until none is left, and the owner hears once of each one out of range. Their
 *       conditions still live in {@code takeUpWaiting}.</li>
 *   <li>Row 6 does nothing until story S0.2.3.</li>
 * </ul>
 *
 * <p>Four conditions about this work still live here, not in the table: the "unit done, next waits" branch of
 * {@link #work}, which finishes the triage table's FINISH_UNIT_THEN_START; "near" and "told once" in
 * {@code takeUpWaiting}; ending the working off of the backlog when it is empty; and the room check in
 * {@code setAsideOrStop}, which stops the job for good when the backlog is full.
 *
 * <p>Each path carries out only the answers that belong to its kind of order; any other answer, and an order
 * the table does not know, is answered as not weighed, never guessed at. Whoever gave the order escalates it: the owner
 * who typed it hears that it cannot be weighed, and the AI's order is refused ({@link CompanionOrders}).
 *
 * <p>Known limits: Paper only, as the rest of the demo companion. Nothing here survives a restart.
 */
final class Workload {
    private final CurrentErrand current;
    private final Backlog<WaitingJob> backlog = new Backlog<>();
    private final Owner owner;
    private final Consumer<String> say;
    /** A new errand that waits for the piece of work in hand to be finished. Only ever set with an errand in hand. */
    private Errand next;
    /** True after an errand ends, until a follow or hold order: waiting jobs are taken up as they come in range. */
    private boolean workingOffBacklog;

    Workload(Owner owner, Consumer<String> say) {
        this.owner = owner;
        this.say = say;
        this.current = new CurrentErrand(say);
    }

    boolean hasErrand() {
        return !current.isEmpty();
    }

    int waitingJobs() {
        return backlog.size();
    }

    /** The errand in hand, if any. The loop's snapshot reads it. */
    Optional<Errand> inHand() {
        return current.inHand();
    }

    /** The jobs set aside, oldest first. The loop's snapshot reads them. */
    List<WaitingJob> waiting() {
        return backlog.waiting();
    }

    /**
     * A follow or hold order. Obeyed at once; the job in hand goes on the backlog as it is, or, with the backlog
     * full, ends early. Empty if the triage table did not weigh it, the owner told nothing here: whoever gave the order
     * says who is told what ({@link CompanionOrders}); otherwise what it did to the work in hand, the job first, then the
     * errand that waited for it (loop contract, section 3).
     */
    Optional<List<Effect>> obey(String orderWord, Worker worker) {
        Decision decision = triage(orderWord);
        switch (decision) {
            case OBEY_NOW, OBEY_NOW_SHELVING_JOB -> {
                List<Effect> effects = new ArrayList<>();
                if (hasErrand()) {
                    effects.add(setAsideOrStop(worker, TriageLines::setAsideForAnOrder));
                }
                setAsideNext(worker).ifPresent(effects::add);
                workingOffBacklog = false;
                return Optional.of(effects);
            }
            default -> {
                return Optional.empty();
            }
        }
    }

    /**
     * A new errand: started now, or once the piece of work in hand is finished, with the job in hand set aside; or
     * refused, the backlog having no room for what would be set aside. Empty if the triage table did not weigh it, the
     * owner told nothing here: whoever gave the order says who is told what.
     */
    Optional<WorkOutcome> schedule(Errand errand, Worker worker) {
        JobInHand job = current.jobInHand();
        Decision decision = triage(errand.orderWord());
        if (decision != Decision.START_NOW && decision != Decision.START_NOW_SHELVING_JOB
                && decision != Decision.FINISH_UNIT_THEN_START) {
            return Optional.empty();
        }
        int toSetAside = (job == JobInHand.NONE ? 0 : 1) + (next == null ? 0 : 1);
        if (!backlog.hasRoomFor(toSetAside)) {
            owner.tell(TriageLines.backlogFull());
            return Optional.of(WorkOutcome.of(Outcome.REFUSED_BACKLOG_FULL));
        }
        List<Effect> effects = new ArrayList<>();
        setAsideNext(worker).ifPresent(effects::add);
        switch (decision) {
            case FINISH_UNIT_THEN_START -> {
                next = errand;
                owner.tell(TriageLines.finishUnitFirst(current.inHand().orElseThrow().partDone().orElseThrow(), errand));
                return Optional.of(new WorkOutcome(Outcome.STARTS_AFTER_UNIT, effects));
            }
            case START_NOW_SHELVING_JOB -> {
                effects.add(setAsideOrStop(worker, TriageLines::setAsideForAnErrand));
                current.start(errand, worker);
            }
            default -> current.start(errand, worker);
        }
        return Optional.of(new WorkOutcome(Outcome.STARTED, effects));
    }

    /** One tick of work on the errand in hand. Call only with one in hand. */
    void work(Worker worker) {
        if (WorkArea.ownerIsFar(worker) && jobSetAsideForOwnerFar(worker)) {
            return;
        }
        if (!current.work(worker)) {
            errandEnded(worker);
        } else if (next != null && current.jobInHand() != JobInHand.MID_UNIT) {
            // The unit is finished: the triage table's FINISH_UNIT_THEN_START (E-06 row 1) is carried out to its end.
            setAsideOrStop(worker, TriageLines::setAsideForAnErrand);
            startNext(worker);
        }
    }

    /**
     * With no errand in hand: takes up the oldest waiting job near the owner, if it is working off its backlog. This
     * carries out E-06 rows 5 and 5a over the ticks after an errand ended, as the owner comes near each waiting job.
     */
    void idle(Worker worker) {
        if (workingOffBacklog) {
            takeUpWaiting(worker, false);
        }
    }

    void pause(Worker worker) {
        current.pause(worker);
    }

    /**
     * {@code /companion resume}: back to the waiting jobs, the oldest near the owner first. Each job too far away that is
     * named beside the one taken up is one {@code told_out_of_range}; with none taken up, those lines are the outcome's own.
     */
    WorkOutcome resume(Worker worker) {
        if (backlog.isEmpty()) {
            owner.tell(TriageLines.NOTHING_WAITS);
            return WorkOutcome.of(Outcome.NOTHING_WAITING);
        }
        workingOffBacklog = true;
        if (hasErrand()) {
            owner.tell(TriageLines.busyWith(current.inHand().orElseThrow()));
            return WorkOutcome.of(Outcome.BUSY);
        }
        TakenUp taken = takeUpWaiting(worker, true);
        if (!taken.tookOne()) {
            return WorkOutcome.of(Outcome.WAITING_OUT_OF_RANGE);
        }
        return new WorkOutcome(Outcome.RESUMED, Collections.nCopies(taken.toldOutOfRange(), Effect.TOLD_OUT_OF_RANGE));
    }

    /** {@code /companion backlog}: what waits, oldest first, with the place of any piece of work left half done. */
    void tellBacklog() {
        Optional<Errand.PartDone> unit = current.inHand().flatMap(Errand::partDone);
        if (backlog.isEmpty() && next == null) {
            owner.tell(TriageLines.NOTHING_WAITS);
            return;
        }
        if (!backlog.isEmpty()) {
            TriageLines.backlog(backlog.waiting()).forEach(owner::tell);
        }
        if (next != null && unit.isPresent()) {
            owner.tell(TriageLines.nextAfterUnit(next, unit.get()));
        }
    }

    /** {@code /companion drop}: forgets every waiting job, and names each piece of work nothing will finish now. */
    boolean drop() {
        List<WaitingJob> forgotten = backlog.clear();
        if (forgotten.isEmpty()) {
            owner.tell(TriageLines.NOTHING_WAITS);
            return false;
        }
        say.accept("backlog dropped: " + forgotten.size() + " waiting");
        owner.tell(TriageLines.dropped(forgotten));
        return true;
    }

    /** The companion is made fresh, its owner leaves, or it dies: the errand in hand ends early and nothing waits. */
    void forgetAll(Worker worker) {
        current.endEarly(worker);
        next = null;
        workingOffBacklog = false;
        List<WaitingJob> forgotten = backlog.clear();
        if (!forgotten.isEmpty()) {
            say.accept("backlog cleared: " + forgotten.size() + " waiting");
        }
    }

    /**
     * Asks the events table about this event in the companion's state now. An answer of no row (E-06 row 14) is also
     * written to the log, naming the event, for example "no row matches: owner far"; the owner is told nothing new.
     */
    private CompanionEvents.Decision ask(Event event) {
        CompanionEvents.Decision decision = CompanionEvents.decide(event, state());
        if (decision == CompanionEvents.Decision.NO_ROW) {
            say.accept("no row matches: " + event.name().toLowerCase(Locale.ROOT).replace('_', ' '));
        }
        return decision;
    }

    /** E-06 row 1: a new order goes to the triage table. Any other answer is taken as an order it cannot weigh. */
    private Decision triage(String orderWord) {
        return ask(Event.NEW_ORDER) == CompanionEvents.Decision.USE_TRIAGE
                ? Triage.decide(orderWord, current.jobInHand())
                : Decision.ASK_OWNER;
    }

    /**
     * The event OWNER_FAR, raised on each tick its owner is more than the leash away (E-06 rows 2, 3 and 3a). True if
     * the job was set aside; false if the errand's tick is to run.
     */
    private boolean jobSetAsideForOwnerFar(Worker worker) {
        return switch (ask(Event.OWNER_FAR)) {
            case SET_JOB_ASIDE -> {
                setAsideOrStop(worker, TriageLines::setAsideOwnerFar);
                setAsideNext(worker);
                workingOffBacklog = false;
                yield true;
            }
            // Row 3 is carried out by handing the tick to the errand: its own owner-far stop, first in its tick, ends it
            // for good with its stop line and tally. Only GatherWood and HarvestCrops can be mid-unit, and both have it.
            case STOP_JOB_FOR_GOOD -> false;
            // Row 3a: the errand's own rule decides.
            case CARRY_ON -> false;
            // No other answer comes for this event with an errand in hand (CompanionEventsTest walks every state). Were one
            // to come, ask() has logged a no-row answer, and the errand's tick runs as it did before the table.
            default -> false;
        };
    }

    /** The event ERRAND_ENDED, raised once each time an errand ends (E-06 rows 4 to 6). */
    private void errandEnded(Worker worker) {
        switch (ask(Event.ERRAND_ENDED)) {
            case START_NEXT -> startNext(worker);
            // Rows 5 and 5a are carried out on the idle ticks that follow (idle()); row 6 sets the flag too, and so does
            // a no-row answer, which ask() has logged.
            default -> workingOffBacklog = true;
        }
    }

    /**
     * The companion as the events table sees it, in plain values. Both 16-block distances are measured on this side:
     * {@link WorkArea#ownerIsFar} raises OWNER_FAR, and {@link WaitingJob#isNear} gives what waits near the owner.
     */
    private CompanionEvents.State state() {
        return new CompanionEvents.State(current.jobInHand(), backlog.hasRoomFor(1), next != null, whatWaits());
    }

    private Waiting whatWaits() {
        if (backlog.isEmpty()) {
            return Waiting.NOTHING;
        }
        return backlog.waiting().stream().anyMatch(job -> job.isNear(owner))
                ? Waiting.ONE_NEAR_OWNER
                : Waiting.ONLY_OUT_OF_RANGE;
    }

    private void startNext(Worker worker) {
        Errand starting = next;
        next = null;
        current.start(starting, worker);
    }

    /** How many waiting jobs too far away the owner was told of, and whether one near them was taken up. */
    private record TakenUp(int toldOutOfRange, boolean tookOne) {
    }

    /** Takes up the oldest waiting job near the owner. Of each one too far away the owner hears once, or always if they asked. */
    private TakenUp takeUpWaiting(Worker worker, boolean asked) {
        int told = 0;
        for (WaitingJob job : backlog.waiting()) {
            if (!job.isNear(owner) && (asked || !job.ownerToldWhereItWaits())) {
                owner.tell(TriageLines.waitsOutOfRange(job, owner.location()));
                job.noteOwnerToldWhereItWaits();
                told++;
            }
        }
        Optional<WaitingJob> taken = backlog.takeOldest(job -> job.isNear(owner));
        taken.ifPresent(job -> {
            current.takeUp(job.errand(), worker);
            owner.tell(TriageLines.backTo(job.errand()));
        });
        if (backlog.isEmpty()) {
            workingOffBacklog = false;
        }
        return new TakenUp(told, taken.isPresent());
    }

    /**
     * The job in hand goes on the backlog, and the owner hears how. With the backlog full it ends early instead,
     * as every errand did before triage, and the owner hears what is left unfinished. Returns which of the two it was.
     */
    private Effect setAsideOrStop(Worker worker, Function<Errand, String> tellingHow) {
        if (!backlog.hasRoomFor(1)) {
            owner.tell(TriageLines.stoppedForGood(current.inHand().orElseThrow()));
            current.endEarly(worker);
            return Effect.JOB_STOPPED;
        }
        Errand aside = current.setAside(worker);
        backlog.add(new WaitingJob(aside, worker.body().getLocation()));
        owner.tell(tellingHow.apply(aside));
        return Effect.JOB_SET_ASIDE;
    }

    /**
     * An errand that was waiting for the piece of work in hand goes on the backlog, never started, if there is room.
     * Returns which of the two it was, or empty with no such errand.
     */
    private Optional<Effect> setAsideNext(Worker worker) {
        if (next == null) {
            return Optional.empty();
        }
        Errand waiting = next;
        next = null;
        if (backlog.add(new WaitingJob(waiting, worker.body().getLocation()))) {
            say.accept("errand shelved: " + waiting.name());
            owner.tell(TriageLines.setAsideForAnErrand(waiting));
            return Optional.of(Effect.WAITING_ERRAND_SET_ASIDE);
        }
        say.accept("errand dropped: " + waiting.name());
        owner.tell(TriageLines.backlogFull());
        return Optional.of(Effect.WAITING_ERRAND_DROPPED);
    }
}
