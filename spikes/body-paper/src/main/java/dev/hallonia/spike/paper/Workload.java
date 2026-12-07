package dev.hallonia.spike.paper;

import dev.hallonia.spike.core.Backlog;
import dev.hallonia.spike.core.Triage;
import dev.hallonia.spike.core.Triage.Decision;
import dev.hallonia.spike.core.Triage.JobInHand;
import java.util.List;
import java.util.Optional;
import java.util.function.Consumer;
import java.util.function.Function;

/**
 * Everything a companion has been asked to do and has not done: the errand in hand, a new errand waiting for
 * the piece of work in hand to be finished, and the backlog of errands set aside. A new order is weighed
 * against the job in hand by the triage table ({@link Triage}), and this carries out its answer. Whenever an
 * errand ends, the oldest waiting errand near the owner is taken up again, until none is left; a follow or
 * hold order stops that until the owner sends it back ({@link #resume}) or another errand ends.
 *
 * <p>Its owner walking more than the leash away in the middle of a tree or a plot is treated like a follow
 * order: the errand is set aside as it is, and not taken up again by itself, rather than dropped with the work
 * half done. With nothing half done, or no room on the backlog, the errand stops as it always did.
 *
 * <p>Each path carries out only the answers that belong to its kind of order; any other answer, and an order
 * the table does not know, is put to the owner (functional escalation), never guessed at.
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
     * full, ends early. False if the order was not obeyed, and the owner has been told why.
     */
    boolean obey(String orderWord, Worker worker) {
        Decision decision = Triage.decide(orderWord, current.jobInHand());
        switch (decision) {
            case OBEY_NOW, OBEY_NOW_SHELVING_JOB -> {
                if (hasErrand()) {
                    setAsideOrStop(worker, TriageLines::setAsideForAnOrder);
                }
                setAsideNext(worker);
                workingOffBacklog = false;
                return true;
            }
            default -> {
                owner.tell(TriageLines.cannotWeigh(orderWord));
                return false;
            }
        }
    }

    /**
     * A new errand: started now, or once the piece of work in hand is finished, with the job in hand set aside.
     * False if it was not taken on, and the owner has been told why.
     */
    boolean schedule(Errand errand, Worker worker) {
        JobInHand job = current.jobInHand();
        Decision decision = Triage.decide(errand.orderWord(), job);
        if (decision != Decision.START_NOW && decision != Decision.START_NOW_SHELVING_JOB
                && decision != Decision.FINISH_UNIT_THEN_START) {
            owner.tell(TriageLines.cannotWeigh(errand.orderWord()));
            return false;
        }
        int toSetAside = (job == JobInHand.NONE ? 0 : 1) + (next == null ? 0 : 1);
        if (!backlog.hasRoomFor(toSetAside)) {
            owner.tell(TriageLines.backlogFull());
            return false;
        }
        setAsideNext(worker);
        switch (decision) {
            case FINISH_UNIT_THEN_START -> {
                next = errand;
                owner.tell(TriageLines.finishUnitFirst(current.inHand().orElseThrow().partDone().orElseThrow(), errand));
            }
            case START_NOW_SHELVING_JOB -> {
                setAsideOrStop(worker, TriageLines::setAsideForAnErrand);
                current.start(errand, worker);
            }
            default -> current.start(errand, worker);
        }
        return true;
    }

    /** One tick of work on the errand in hand. Call only with one in hand. */
    void work(Worker worker) {
        if (ownerLeftMidUnit(worker)) {
            setAsideOrStop(worker, TriageLines::setAsideOwnerFar);
            setAsideNext(worker);
            workingOffBacklog = false;
        } else if (!current.work(worker)) {
            afterAnErrandEnded(worker);
        } else if (next != null && current.jobInHand() != JobInHand.MID_UNIT) {
            setAsideOrStop(worker, TriageLines::setAsideForAnErrand);
            startNext(worker);
        }
    }

    /** With no errand in hand: takes up the oldest waiting job near the owner, if it is working off its backlog. */
    void idle(Worker worker) {
        if (workingOffBacklog) {
            takeUpWaiting(worker, false);
        }
    }

    void pause(Worker worker) {
        current.pause(worker);
    }

    /** {@code /companion resume}: back to the waiting jobs, the oldest near the owner first. */
    void resume(Worker worker) {
        if (backlog.isEmpty()) {
            owner.tell(TriageLines.NOTHING_WAITS);
            return;
        }
        workingOffBacklog = true;
        if (hasErrand()) {
            owner.tell(TriageLines.busyWith(current.inHand().orElseThrow()));
            return;
        }
        takeUpWaiting(worker, true);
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
    void drop() {
        List<WaitingJob> forgotten = backlog.clear();
        if (forgotten.isEmpty()) {
            owner.tell(TriageLines.NOTHING_WAITS);
            return;
        }
        say.accept("backlog dropped: " + forgotten.size() + " waiting");
        owner.tell(TriageLines.dropped(forgotten));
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

    /** Hallonia's own rule, beside the triage table: walking away is not an order, but it is the owner's to make. */
    private boolean ownerLeftMidUnit(Worker worker) {
        return current.jobInHand() == JobInHand.MID_UNIT && WorkArea.ownerIsFar(worker) && backlog.hasRoomFor(1);
    }

    private void afterAnErrandEnded(Worker worker) {
        if (next != null) {
            startNext(worker);
            return;
        }
        workingOffBacklog = true;
    }

    private void startNext(Worker worker) {
        Errand starting = next;
        next = null;
        current.start(starting, worker);
    }

    /** Takes up the oldest waiting job near the owner. Of each one too far away the owner hears once, or always if they asked. */
    private void takeUpWaiting(Worker worker, boolean asked) {
        for (WaitingJob job : backlog.waiting()) {
            if (!job.isNear(owner) && (asked || !job.ownerToldWhereItWaits())) {
                owner.tell(TriageLines.waitsOutOfRange(job, owner.location()));
                job.noteOwnerToldWhereItWaits();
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
    }

    /**
     * The job in hand goes on the backlog, and the owner hears how. With the backlog full it ends early instead,
     * as every errand did before triage, and the owner hears what is left unfinished.
     */
    private void setAsideOrStop(Worker worker, Function<Errand, String> tellingHow) {
        if (!backlog.hasRoomFor(1)) {
            owner.tell(TriageLines.stoppedForGood(current.inHand().orElseThrow()));
            current.endEarly(worker);
            return;
        }
        Errand aside = current.setAside(worker);
        backlog.add(new WaitingJob(aside, worker.body().getLocation()));
        owner.tell(tellingHow.apply(aside));
    }

    /** An errand that was waiting for the piece of work in hand goes on the backlog, never started, if there is room. */
    private void setAsideNext(Worker worker) {
        if (next == null) {
            return;
        }
        Errand waiting = next;
        next = null;
        if (backlog.add(new WaitingJob(waiting, worker.body().getLocation()))) {
            say.accept("errand shelved: " + waiting.name());
            owner.tell(TriageLines.setAsideForAnErrand(waiting));
        } else {
            say.accept("errand dropped: " + waiting.name());
            owner.tell(TriageLines.backlogFull());
        }
    }
}
