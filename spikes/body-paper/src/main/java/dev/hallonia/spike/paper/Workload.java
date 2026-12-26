package dev.hallonia.spike.paper;

import dev.hallonia.spike.core.Backlog;
import dev.hallonia.spike.core.CompanionEvents;
import dev.hallonia.spike.core.CompanionEvents.Event;
import dev.hallonia.spike.core.CompanionEvents.Waiting;
import dev.hallonia.spike.core.Triage;
import dev.hallonia.spike.core.Triage.Decision;
import dev.hallonia.spike.core.Triage.JobInHand;
import dev.hallonia.spike.core.loop.Effect;
import dev.hallonia.spike.core.loop.Escalation;
import dev.hallonia.spike.core.loop.EventDetail;
import dev.hallonia.spike.core.loop.Outcome;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.Supplier;

/**
 * Everything a companion has been asked to do and has not done: the errand in hand, a new errand waiting for
 * the piece of work in hand to be finished, and the backlog of errands set aside. This raises the companion's
 * events (a new order, their owner more than 16 blocks away, an errand ended, time passed), asks the companion events
 * table ({@link CompanionEvents}, E-06 section 5) what to do, and carries out the answer. Not every row drives what the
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
 *   <li>Rows 6 and 13 are acted on from the table's answer, and so is row 14 for every event except an order: whatever
 *       the table answers for an ended errand that is not rows 4 to 5a, for time passed, and for the owner far that is
 *       not rows 2 to 3a, is handed as it is to the one route that says who is asked ({@link Escalate},
 *       {@link LoopCompanions#escalated}); nothing is decided here for them. Row 6 does not set the working off of the
 *       backlog going: nothing waits. An order the tables cannot weigh is escalated by its entry point as the fallback
 *       ({@link CompanionOrders}, {@link DemoCompanion#start}), because the triage table's answer is not an events-table
 *       decision: {@code triage} folds every answer it cannot carry out into one, and the entry point hands on row
 *       14.</li>
 * </ul>
 *
 * <p>A follow or hold that comes after a crop is harvested and before its seed is planted back waits for that step
 * ({@link #waitingOrder}, heuristic F2), and is obeyed on the tick the step is over, or earlier if the errand ends or
 * is set aside, a fight starts or the companion goes to bed ({@link #obeyWaitingOrder}).
 *
 * <p>Every errand that ends by its own tick ends through {@link #work}: a full pack's ending is followed there by the
 * owner's full-pack line ({@link FullPackNotice}; the loop contract, W4), for the gathering, crafting and smelting
 * errands alike, before the table is asked.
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
final class Workload implements WorkView {
    private final CurrentErrand current;
    private final Backlog<WaitingJob> backlog = new Backlog<>();
    /** What the owner is told, with the name of the companion whose work it is, which every line carries. */
    private final TriageLines lines;
    private final Owner owner;
    private final Consumer<String> say;
    private final Escalate escalate;
    /** Told every answer either table gives, for the decision log (S0.2.5); it decides nothing. */
    private final TableAnswers answers;
    private final CompanionEvents.Table table;
    /** What the companion's current body works with; read once as each call begins, and never changed inside one. */
    private final Supplier<Worker> currentWorker;
    /** A new errand that waits for the piece of work in hand to be finished. Only ever set with an errand in hand. */
    private Errand next;
    /** A follow or hold that waits for the seed of a harvested plot to go back; what to do to be obeyed. */
    private Runnable waitingOrder;
    /** True after an errand ends, until a follow or hold order: waiting jobs are taken up as they come in range. */
    private boolean workingOffBacklog;

    /**
     * {@code table}: the core's own, {@link CompanionEvents#TABLE}, in play; another only in a check.
     * {@code currentWorker}: what the companion's current body works with, which changes only when a new body is made.
     */
    Workload(TriageLines lines, Owner owner, Consumer<String> say, Escalate escalate, TableAnswers answers,
             CompanionEvents.Table table, Supplier<Worker> currentWorker) {
        this.lines = lines;
        this.owner = owner;
        this.say = say;
        this.escalate = escalate;
        this.answers = answers;
        this.table = table;
        this.currentWorker = currentWorker;
        this.current = new CurrentErrand(say);
    }

    @Override
    public boolean hasErrand() {
        return !current.isEmpty();
    }

    @Override
    public int waitingJobs() {
        return backlog.size();
    }

    /** The errand in hand, if any. The loop's snapshot reads it. */
    @Override
    public Optional<Errand> inHand() {
        return current.inHand();
    }

    /** The jobs set aside, oldest first. The loop's snapshot reads them. */
    @Override
    public List<WaitingJob> waiting() {
        return backlog.waiting();
    }

    /**
     * A follow or hold order. Obeyed at once; the job in hand goes on the backlog as it is, or, with the backlog
     * full, ends early. With a crop harvested and its seed not yet planted it is kept instead, the owner is told so,
     * and it is obeyed when that step is over. {@code standing} is what makes the companion follow or hold, run when
     * the order is obeyed. Empty if the triage table did not weigh it, the owner told nothing here: whoever gave the
     * order says who is told what ({@link CompanionOrders}); otherwise the outcome, with what it did to the work in
     * hand, the job first, then the errand that waited for it (loop contract, section 3).
     */
    Optional<WorkOutcome> obey(String orderWord, Runnable standing) {
        Worker worker = currentWorker.get();
        Decision decision = triage(orderWord);
        switch (decision) {
            case OBEY_NOW, OBEY_NOW_SHELVING_JOB -> {
                return Optional.of(new WorkOutcome(Outcome.DONE, obeyNow(worker, standing)));
            }
            case OBEY_AFTER_STEP -> {
                waitingOrder = standing;
                owner.tell(lines.finishPlotFirst(current.inHand().orElseThrow().partDone().orElseThrow(), orderWord));
                return Optional.of(WorkOutcome.of(Outcome.STARTS_AFTER_UNIT));
            }
            default -> {
                return Optional.empty();
            }
        }
    }

    /** The order is obeyed: the job in hand goes on the backlog, or ends early, and so does the errand that waited. */
    private List<Effect> obeyNow(Worker worker, Runnable standing) {
        List<Effect> effects = new ArrayList<>();
        if (hasErrand()) {
            effects.add(setAsideOrStop(worker, lines::setAsideForAnOrder));
        }
        setAsideNext(worker).ifPresent(effects::add);
        workingOffBacklog = false;
        standing.run();
        return effects;
    }

    /**
     * A fight has started or the companion is going to bed: a follow or hold that waited for a seed is obeyed now, the
     * plot left as it is. A meal does not end the wait. Nothing happens with no order waiting.
     */
    void obeyWaitingOrder() {
        obeyWaitingOrder(currentWorker.get());
    }

    /** True if an order was waiting and is now obeyed. */
    private boolean obeyWaitingOrder(Worker worker) {
        if (waitingOrder == null) {
            return false;
        }
        Runnable standing = waitingOrder;
        waitingOrder = null;
        obeyNow(worker, standing);
        return true;
    }

    /**
     * The owner has asked for work since the follow or hold that waits, and the last word counts: the order holds for
     * when there is no work, as if it had been obeyed first, and the job in hand is not set aside for it. True if one
     * waited.
     */
    private boolean workAskedForSinceOrder() {
        if (waitingOrder == null) {
            return false;
        }
        waitingOrder.run();
        waitingOrder = null;
        return true;
    }

    /** A plot or a tree: a unit that must be finished before a new errand starts. */
    private boolean unitInHand() {
        JobInHand job = current.jobInHand();
        return job == JobInHand.MID_UNIT || job == JobInHand.HARVESTED_NOT_PLANTED;
    }

    /**
     * A new errand: started now, or once the piece of work in hand is finished, with the job in hand set aside; or
     * refused, the backlog having no room for what would be set aside. Empty if the triage table did not weigh it, the
     * owner told nothing here: whoever gave the order says who is told what.
     */
    Optional<WorkOutcome> schedule(Errand errand) {
        Worker worker = currentWorker.get();
        JobInHand job = current.jobInHand();
        Decision decision = triage(errand.orderWord());
        if (decision != Decision.START_NOW && decision != Decision.START_NOW_SHELVING_JOB
                && decision != Decision.FINISH_UNIT_THEN_START) {
            return Optional.empty();
        }
        int toSetAside = (job == JobInHand.NONE ? 0 : 1) + (next == null ? 0 : 1);
        if (!backlog.hasRoomFor(toSetAside)) {
            owner.tell(lines.backlogFull());
            return Optional.of(WorkOutcome.of(Outcome.REFUSED_BACKLOG_FULL));
        }
        workAskedForSinceOrder();
        List<Effect> effects = new ArrayList<>();
        setAsideNext(worker).ifPresent(effects::add);
        switch (decision) {
            case FINISH_UNIT_THEN_START -> {
                next = errand;
                owner.tell(lines.finishUnitFirst(current.inHand().orElseThrow().partDone().orElseThrow(), errand));
                return Optional.of(new WorkOutcome(Outcome.STARTS_AFTER_UNIT, effects));
            }
            case START_NOW_SHELVING_JOB -> {
                effects.add(setAsideOrStop(worker, lines::setAsideForAnErrand));
                current.start(errand, worker);
            }
            default -> current.start(errand, worker);
        }
        return Optional.of(new WorkOutcome(Outcome.STARTED, effects));
    }

    /** One tick of work on the errand in hand. Call only with one in hand. */
    void work() {
        Worker worker = currentWorker.get();
        if (WorkArea.ownerIsFar(worker) && jobSetAsideForOwnerFar(worker)) {
            return;
        }
        Optional<EventDetail.GoalFinished> ended;
        try {
            ended = current.work(worker);
        } catch (RuntimeException broken) {
            if (current.threw()) {
                stopForGoingWrong(worker, broken);
            }
            throw broken;
        }
        current.ranClean();
        if (ended.isPresent()) {
            errandEnded(worker, ended.get());
        } else if (waitingOrder != null && current.jobInHand() != JobInHand.HARVESTED_NOT_PLANTED) {
            // The seed is back: the follow or hold that waited for it is obeyed, and with it the errand that waited.
            obeyWaitingOrder(worker);
        } else if (next != null && !unitInHand()) {
            // The unit is finished: the triage table's FINISH_UNIT_THEN_START (E-06 row 1) is carried out to its end.
            setAsideOrStop(worker, lines::setAsideForAnErrand);
            startNext(worker);
        }
    }

    /**
     * The errand's own tick has thrown on {@link dev.hallonia.spike.core.PartTrouble#ERRAND_TRIES} tries in a row: it
     * is stopped for good. It is taken out of hand first; the owner is told once; then it goes the way of any errand
     * that ended, so that the next job or the waiting jobs follow and an AI hears of it. It is not put on the backlog
     * ({@code /companion resume} would bring the same failure back) and no item is moved: what a smelting errand
     * left in a furnace stays there, as when an errand is dropped. Whatever this asks of the broken errand or of what
     * follows may throw too; that is added to {@code original} as suppressed, and the caller throws {@code original}.
     */
    private void stopForGoingWrong(Worker worker, RuntimeException original) {
        CurrentErrand.Stopped stopped = current.stopForGood(worker, original);
        // Each on its own: an owner who cannot be told must not keep the job that waits from starting.
        CurrentErrand.contained(original, () -> owner.tell(
                lines.stoppedForGoingWrong(stopped.doing(), stopped.unfinished())));
        CurrentErrand.contained(original, () -> errandEnded(worker, new EventDetail.GoalFinished(stopped.name(),
                EventDetail.ReasonCode.OTHER, "it kept going wrong", "")));
    }

    /**
     * The event TIME_PASSED: E-06 row 13's interval has run out with an AI attached (the loop's clock asks). The table's
     * answer goes to the route as it is, whatever the companion is doing, and wherever their body is.
     */
    @Override
    public void timePassed() {
        escalate.escalated(ask(Event.TIME_PASSED), Escalation.Raised.of(Event.TIME_PASSED));
    }

    /**
     * With no errand in hand: takes up the oldest waiting job near the owner, if it is working off its backlog. This
     * carries out E-06 rows 5 and 5a over the ticks after an errand ended, as the owner comes near each waiting job.
     */
    void idle() {
        Worker worker = currentWorker.get();
        if (workingOffBacklog) {
            takeUpWaiting(worker, false);
        }
    }

    void pause() {
        current.pause(currentWorker.get());
    }

    /**
     * {@code /companion resume}: back to the waiting jobs, the oldest near the owner first. Each job too far away that is
     * named beside the one taken up is one {@code told_out_of_range}; with none taken up, those lines are the outcome's own.
     */
    @Override
    public WorkOutcome resume() {
        Worker worker = currentWorker.get();
        boolean goesOnWithItsJob = workAskedForSinceOrder();
        if (backlog.isEmpty() && !goesOnWithItsJob) {
            owner.tell(lines.nothingWaits());
            return WorkOutcome.of(Outcome.NOTHING_WAITING);
        }
        workingOffBacklog = true;
        if (hasErrand()) {
            owner.tell(lines.busyWith(current.inHand().orElseThrow()));
            return WorkOutcome.of(Outcome.BUSY);
        }
        TakenUp taken = takeUpWaiting(worker, true);
        if (!taken.tookOne()) {
            return WorkOutcome.of(Outcome.WAITING_OUT_OF_RANGE);
        }
        return new WorkOutcome(Outcome.RESUMED, Collections.nCopies(taken.toldOutOfRange(), Effect.TOLD_OUT_OF_RANGE));
    }

    /** {@code /companion backlog}: what waits, oldest first, with the place of any piece of work left half done. */
    @Override
    public void tellBacklog() {
        Optional<Errand.PartDone> unit = current.inHand().flatMap(Errand::partDone);
        if (backlog.isEmpty() && next == null) {
            owner.tell(lines.nothingWaits());
            return;
        }
        if (!backlog.isEmpty()) {
            lines.backlog(backlog.waiting()).forEach(owner::tell);
        }
        if (next != null && unit.isPresent()) {
            owner.tell(lines.nextAfterUnit(next, unit.get()));
        }
    }

    /** {@code /companion drop}: forgets every waiting job, and names each piece of work nothing will finish now. */
    @Override
    public boolean drop() {
        List<WaitingJob> forgotten = backlog.clear();
        if (forgotten.isEmpty()) {
            owner.tell(lines.nothingWaits());
            return false;
        }
        say.accept("backlog dropped: " + forgotten.size() + " waiting");
        owner.tell(lines.dropped(forgotten));
        return true;
    }

    /** The companion is made fresh, its owner leaves, or it dies: the errand in hand ends early and nothing waits. */
    void forgetAll() {
        current.endEarly(currentWorker.get());
        next = null;
        waitingOrder = null;
        workingOffBacklog = false;
        List<WaitingJob> forgotten = backlog.clear();
        if (!forgotten.isEmpty()) {
            say.accept("backlog cleared: " + forgotten.size() + " waiting");
        }
    }

    /**
     * Asks the events table about this event in the companion's state now. An answer of no row (E-06 row 14) is also
     * written to the log, naming the event, for example "no row matches: owner far", whoever is then asked. Every
     * answer is told on for the decision log, in the step that carries it out; the core writes a line only for the rows
     * that write one (S0.2.5, criterion 9), so the answer asked on every tick the owner is far writes none.
     */
    private CompanionEvents.Decision ask(Event event) {
        CompanionEvents.Decision decision = table.decide(event, state());
        answers.answered(decision);
        if (decision == CompanionEvents.Decision.NO_ROW) {
            say.accept("no row matches: " + event.name().toLowerCase(Locale.ROOT).replace('_', ' '));
        }
        return decision;
    }

    /**
     * E-06 row 1: a new order goes to the triage table. Any other answer is taken as an order it cannot weigh: the events
     * table's own "no row", whose log line {@link #ask} has written, and the triage table's "ask the owner" alike. Its
     * entry point escalates it as row 14, the fallback, since the triage table's answer is not an events-table decision.
     * Nothing in play reaches it.
     */
    private Decision triage(String orderWord) {
        if (ask(Event.NEW_ORDER) != CompanionEvents.Decision.USE_TRIAGE) {
            return Decision.ASK_OWNER;
        }
        Decision weighed = Triage.decide(orderWord, current.jobInHand());
        answers.triaged(weighed);
        return weighed;
    }

    /**
     * The event OWNER_FAR, raised on each tick its owner is more than the leash away (E-06 rows 2, 3 and 3a). True if
     * the job was set aside; false if the errand's tick is to run.
     */
    private boolean jobSetAsideForOwnerFar(Worker worker) {
        CompanionEvents.Decision decision = ask(Event.OWNER_FAR);
        return switch (decision) {
            case SET_JOB_ASIDE -> {
                setAsideOrStop(worker, lines::setAsideOwnerFar);
                setAsideNext(worker);
                workingOffBacklog = false;
                obeyWaitingOrder(worker);
                yield true;
            }
            // Row 3 is carried out by handing the tick to the errand: its own owner-far stop, first in its tick, ends it
            // for good with its stop line and tally. Only GatherWood and HarvestCrops can be mid-unit, and both have it.
            case STOP_JOB_FOR_GOOD -> false;
            // Row 3a: the errand's own rule decides.
            case CARRY_ON -> false;
            // No other answer comes for this event with an errand in hand (CompanionEventsTest walks every state). Were one
            // to come, it goes to the route as it is (row 14), and the errand's tick runs as it did before the table.
            default -> {
                escalate.escalated(decision, Escalation.Raised.of(Event.OWNER_FAR));
                yield false;
            }
        };
    }

    /**
     * The event ERRAND_ENDED, raised once each time an errand ends by its own tick (E-06 rows 4 to 6). A full pack's
     * ending is followed by the owner's full-pack line first, whatever the table answers: its stop line has just been
     * told (the loop contract, W4: the line follows the stop line).
     */
    private void errandEnded(Worker worker, EventDetail.GoalFinished ended) {
        if (ended.reasonCode() == EventDetail.ReasonCode.PACK_FULL) {
            worker.fullPack().tell();
        }
        // A follow or hold that waited for the plot is obeyed first, so that the errand that waited is set aside.
        boolean obeyed = obeyWaitingOrder(worker);
        CompanionEvents.Decision decision = ask(Event.ERRAND_ENDED);
        switch (decision) {
            case START_NEXT -> startNext(worker);
            // Rows 5 and 5a are carried out on the idle ticks that follow (idle()).
            // After a follow or hold they are not, as with one given with no errand in hand.
            case TAKE_UP_OLDEST_NEAR, WAIT_FOR_OWNER_NEAR -> workingOffBacklog = !obeyed;
            // Row 6, and any answer no row gave: the route says who is asked. Row 6 leaves the working off of the backlog
            // alone: nothing waits.
            default -> escalate.escalated(decision, new Escalation.Raised.ErrandEnded(ended));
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
                owner.tell(lines.waitsOutOfRange(job, owner.location()));
                job.noteOwnerToldWhereItWaits();
                told++;
            }
        }
        Optional<WaitingJob> taken = backlog.takeOldest(job -> job.isNear(owner));
        taken.ifPresent(job -> {
            current.takeUp(job.errand(), worker);
            owner.tell(lines.backTo(job.errand()));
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
            owner.tell(lines.stoppedForGood(current.inHand().orElseThrow()));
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
            owner.tell(lines.setAsideForAnErrand(waiting));
            return Optional.of(Effect.WAITING_ERRAND_SET_ASIDE);
        }
        say.accept("errand dropped: " + waiting.name());
        owner.tell(lines.backlogFull());
        return Optional.of(Effect.WAITING_ERRAND_DROPPED);
    }
}
