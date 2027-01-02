package dev.hallonia.spike.paper.workload;

import dev.hallonia.spike.core.Backlog;
import dev.hallonia.spike.core.CompanionEvents.Event;
import dev.hallonia.spike.core.CompanionEvents.Waiting;
import dev.hallonia.spike.core.CompanionEvents;
import dev.hallonia.spike.core.TickParts;
import dev.hallonia.spike.core.Triage.Decision;
import dev.hallonia.spike.core.Triage.JobInHand;
import dev.hallonia.spike.core.Triage;
import dev.hallonia.spike.core.loop.Effect;
import dev.hallonia.spike.core.loop.Escalation;
import dev.hallonia.spike.core.loop.EventDetail;
import dev.hallonia.spike.core.loop.Outcome;
import dev.hallonia.spike.paper.owner.FullPackNotice;
import dev.hallonia.spike.paper.owner.Owner;
import dev.hallonia.spike.paper.work.Errand;
import dev.hallonia.spike.paper.work.WorkArea;
import dev.hallonia.spike.paper.work.Worker;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Deque;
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
 * table ({@link CompanionEvents}, E-06 section 5) what to do, and carries out the answer:
 * <ul>
 *   <li>Rows 1, 2 and 4 are decided by the table and carried out here: a new order goes to the triage table
 *       ({@link Triage}), which weighs it against the job in hand; the owner walking off in the middle of a tree or a
 *       plot sets the job aside as it is, like a follow order, and nothing takes it up again by itself; when an errand
 *       ends, the errand waiting for it starts.</li>
 *   <li>Row 3 stops the job for good: the errand is told to stop ({@link Errand#stopForOwnerFar}), and a gathering
 *       errand does so with its stop line and tally. Row 3a runs the errand's tick, where its own rule decides: a
 *       gathering errand finishes the unit it has begun and begins no other.</li>
 *   <li>Rows 5 and 5a set the working off of the backlog going when an errand has ended, and are carried out by the
 *       idle ticks that follow ({@link #idle}). Each asks the table again, as the owner may have moved: on row 5 the
 *       oldest waiting job near the owner is taken up, on row 5a none is, and on both the owner hears once of each one
 *       out of range.</li>
 *   <li>Rows 6 and 13 are acted on from the table's answer, and so is row 14 for every event except an order: whatever
 *       the table answers for an ended errand that is not rows 4 to 5a, for time passed, and for the owner far that is
 *       not rows 2 to 3a, is handed as it is to the one route that says who is asked ({@link Escalate},
 *       {@link dev.hallonia.spike.paper.LoopCompanions#escalated}); nothing is decided here for them. Row 6 does not
 *       set the working off of the backlog going: nothing waits. An order the tables cannot weigh is escalated by
 *       its entry point as the fallback ({@link dev.hallonia.spike.paper.CompanionOrders},
 *       {@link dev.hallonia.spike.paper.DemoCompanion#start}), because the triage table's answer is not an events-table
 *       decision: {@code triage} folds every answer it cannot carry out into one, and the entry point hands on row
 *       14.</li>
 * </ul>
 *
 * <p>A follow or hold that comes after a crop is harvested and before its seed is planted back waits for that step
 * ({@link #afterThePlot}, heuristic F2), and so does all that is asked after it. When the step is over they are carried
 * out in the order they were given, each as if nothing had waited; earlier if the errand ends or is set aside, a fight
 * starts, the companion goes to bed or they die ({@link #carryOutWhatWaits}). {@link #forgetAll} drops them.
 *
 * <p>A death ends no work ({@link #died}): what they were at goes on by itself once they are back with their owner.
 *
 * <p>Every errand that ends by its own tick ends through {@link #work}: a full pack's ending is followed there by the
 * owner's full-pack line ({@link FullPackNotice}; the loop contract, W4), for the gathering, crafting and smelting
 * errands alike, before the table is asked.
 *
 * <p>Four conditions about this work still live here, not in the table: the "unit done, next waits" branch of
 * {@link #oneTick}, which finishes the triage table's FINISH_UNIT_THEN_START; "told once" in {@code tellOutOfRange};
 * ending the working off of the backlog when it is empty; and the room check in {@code setAsideOrStop}, which stops the
 * job for good when the backlog is full.
 *
 * <p>Each path carries out only the answers that belong to its kind of order; any other answer, and an order
 * the table does not know, is answered as not weighed, never guessed at. Whoever gave the order escalates it: the owner
 * who typed it hears that it cannot be weighed, and the AI's order is refused
 * ({@link dev.hallonia.spike.paper.CompanionOrders}).
 *
 * <p>Known limits: Paper only, as the rest of the demo companion. Nothing here survives a restart.
 */
public final class Workload implements WorkView {
    private final CurrentErrand current;
    private final Backlog<WaitingJob> backlog = new Backlog<>();
    /** What the owner is told, with the name of the companion whose work it is, which every line carries. */
    private final TriageLines lines;
    private final Owner owner;
    private final Consumer<String> say;
    private final Escalate escalate;
    /** Told every answer either table gives and how each job ended, for the decision log; it decides nothing. */
    private final TableAnswers answers;
    private final CompanionEvents.Table table;
    /** What the companion's current body works with; read once as each call begins, and never changed inside one. */
    private final Supplier<Worker> currentWorker;
    /** A new errand that waits for the piece of work in hand to be finished. Only ever set with an errand in hand. */
    private Errand next;
    /** A follow or hold that waits for the seed of a harvested plot, then what was asked after it, in turn. */
    private final Deque<Runnable> afterThePlot = new ArrayDeque<>();
    /** True after an errand ends, until a follow or hold order: waiting jobs are taken up as they come in range. */
    private boolean workingOffBacklog;
    /** From a death until they are near their owner again; see {@link #isOnTheWayBack}. */
    private boolean onTheWayBack;

    /**
     * {@code table}: the core's own, {@link CompanionEvents#TABLE}, in play; another only in a check.
     * {@code currentWorker}: what the companion's current body works with, which changes only when a new body is made.
     */
    public Workload(TriageLines lines, Owner owner, Consumer<String> say, Escalate escalate, TableAnswers answers,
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

    @Override
    public Optional<Errand> inHandOrKeptOverADeath() {
        return inHand().or(() -> backlog.waiting().stream()
                .filter(job -> workingOffBacklog && job.isKeptOverADeath()).findFirst().map(WaitingJob::errand));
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
     * order says who is told what ({@link dev.hallonia.spike.paper.CompanionOrders});
     * otherwise the outcome, with what it did to the work in hand, the job first, then the errand that waited
     * for it (loop contract, section 3).
     */
    public Optional<WorkOutcome> obey(String orderWord, Runnable standing) {
        Worker worker = currentWorker.get();
        Decision decision = triage(orderWord);
        switch (decision) {
            case OBEY_NOW, OBEY_NOW_SHELVING_JOB -> {
                return Optional.of(new WorkOutcome(Outcome.DONE, obeyNow(worker, standing)));
            }
            case OBEY_AFTER_STEP -> {
                return Optional.of(waitBehind(() -> obeyNow(currentWorker.get(), standing), orderWord));
            }
            default -> {
                return Optional.empty();
            }
        }
    }

    /**
     * The order is obeyed: the job in hand goes on the backlog, or ends early, and so does the errand that waited. The
     * order comes first, so that it stands even if putting the job down throws.
     */
    private List<Effect> obeyNow(Worker worker, Runnable standing) {
        workingOffBacklog = false;
        standing.run();
        List<Effect> effects = new ArrayList<>();
        if (hasErrand()) {
            effects.add(setAsideOrStop(worker, lines::setAsideForAnOrder));
        }
        setAsideNext(worker).ifPresent(effects::add);
        return effects;
    }

    /**
     * Carries out, in turn, what waited for a seed. Called from outside when a fight has started or the companion is
     * going to bed, the plot then left as it is; a meal does not end the wait. One that throws does not stop those
     * after it, so nothing is left to overtake an order given later; the first throw is thrown again at the end.
     */
    public void carryOutWhatWaits() {
        TickParts steps = new TickParts();
        while (!afterThePlot.isEmpty()) {
            steps.run(afterThePlot.remove());
        }
        steps.finish();
    }

    /**
     * Tells the owner a line. One that cannot be told is logged and changes nothing else: what is done with the work is
     * done to its end, whether or not the owner hears of it.
     */
    private void tellOwner(String line) {
        try {
            owner.tell(line);
        } catch (RuntimeException untold) {
            say.accept("telling their owner threw: " + untold);
        }
    }

    /** An order waits for the seed of the plot in hand, so whatever is asked now waits behind it. */
    private boolean waitsForSeed() {
        return !afterThePlot.isEmpty() && current.jobInHand() == JobInHand.HARVESTED_NOT_PLANTED;
    }

    /** What is asked waits until the seed is back, behind what waits for it already, and the owner is told so. */
    private WorkOutcome waitBehind(Runnable asked, String then) {
        afterThePlot.add(asked);
        tellOwner(lines.finishPlotFirst(current.inHand().orElseThrow().partDone().orElseThrow(), then));
        return WorkOutcome.of(Outcome.STARTS_AFTER_UNIT);
    }

    /** A plot or a tree: a unit that must be finished before a new errand starts. */
    private boolean unitInHand() {
        JobInHand job = current.jobInHand();
        return job == JobInHand.MID_UNIT || job == JobInHand.HARVESTED_NOT_PLANTED;
    }

    /**
     * A new errand: started now, or once the piece of work in hand is finished, with the job in hand set aside; or
     * refused, the backlog having no room for what would be set aside. Behind a follow or hold that waits for a seed it
     * is weighed again in its turn, against what is in hand then. Empty if the triage table did not weigh it, the owner
     * told nothing here: whoever gave the order says who is told what.
     */
    public Optional<WorkOutcome> schedule(Errand errand) {
        Decision decision = triage(errand.orderWord());
        if (!takesOn(decision)) {
            return Optional.empty();
        }
        if (waitsForSeed()) {
            return Optional.of(waitBehind(
                    () -> takeOn(errand, Triage.decide(errand.orderWord(), current.jobInHand())), errand.name()));
        }
        return Optional.of(takeOn(errand, decision));
    }

    /** The three answers of the triage table that take an errand on. */
    private static boolean takesOn(Decision decision) {
        return decision == Decision.START_NOW || decision == Decision.START_NOW_SHELVING_JOB
                || decision == Decision.FINISH_UNIT_THEN_START;
    }

    /**
     * Whether the backlog has room for what a new errand would set aside: the job in hand, and one that waits for the
     * unit in hand. With neither there is room, but not while more wait than the backlog holds, as after a death: the
     * next death would put the new errand on it too. So never more than one over the most wait, however often they die.
     * The one rule of that room, asked by {@link #takeOn} and by {@link #roomBeforeMovingFor}. It tells and logs
     * nothing: whoever refuses tells.
     */
    private boolean hasRoomForANewErrand() {
        int toSetAside = (hasErrand() ? 1 : 0) + (next == null ? 0 : 1);
        return backlog.hasRoomFor(toSetAside);
    }

    /**
     * Asked by the request screen before it moves anything for an errand
     * ({@link dev.hallonia.spike.paper.DemoCompanion#roomForAnErrand}).
     * With room, true. With none, the order is weighed as {@link #schedule} weighs it, once, and if the table takes
     * it on, it is refused as {@link #takeOn} refuses it: the owner told once. If the table does not weigh it, true:
     * {@link #schedule} then answers as it always did. The exception: while an order waits for the seed of the plot in
     * hand, {@link #schedule} only queues the errand and weighs it again in its turn, when the order has emptied the
     * hand, so there may be room by then. A hand-over is put off then (false, the owner told that the plot is being
     * finished and to ask again); an errand that needs none of the owner's items goes on to {@link #schedule}.
     */
    public boolean roomBeforeMovingFor(String orderWord) {
        if (hasRoomForANewErrand()) {
            return true;
        }
        if (waitsForSeed()) {
            tellOwner(lines.finishingBeforeTakingItems(current.inHand().orElseThrow().partDone().orElseThrow()));
            return false;
        }
        if (!takesOn(triage(orderWord))) {
            return true;
        }
        tellOwner(lines.backlogFull(allThatWait()));
        return false;
    }

    /** The jobs on the backlog, and the errand that waits for the unit in hand, if there is one. */
    private int allThatWait() {
        return backlog.size() + (next == null ? 0 : 1);
    }

    /** Carries out the triage table's answer for a new errand, one of the three that take it on, if there is room. */
    private WorkOutcome takeOn(Errand errand, Decision decision) {
        Worker worker = currentWorker.get();
        if (!hasRoomForANewErrand()) {
            tellOwner(lines.backlogFull(allThatWait()));
            return WorkOutcome.of(Outcome.REFUSED_BACKLOG_FULL);
        }
        List<Effect> effects = new ArrayList<>();
        setAsideNext(worker).ifPresent(effects::add);
        switch (decision) {
            case FINISH_UNIT_THEN_START -> {
                next = errand;
                tellOwner(lines.finishUnitFirst(current.inHand().orElseThrow().partDone().orElseThrow(), errand));
                return new WorkOutcome(Outcome.STARTS_AFTER_UNIT, effects);
            }
            case START_NOW_SHELVING_JOB -> {
                effects.add(setAsideOrStop(worker, lines::setAsideForAnErrand));
                current.start(errand, worker);
            }
            default -> current.start(errand, worker);
        }
        return new WorkOutcome(Outcome.STARTED, effects);
    }

    /**
     * One tick of work on the errand in hand. Call only with one in hand. On each tick its owner is more than the leash
     * away the event OWNER_FAR is raised, and the table's answer carried out (E-06 rows 2, 3 and 3a).
     */
    public void work() {
        Worker worker = currentWorker.get();
        if (!WorkArea.ownerIsFar(worker)) {
            oneTick(worker, current::work);
            return;
        }
        CompanionEvents.Decision decision = ask(Event.OWNER_FAR);
        switch (decision) {
            case SET_JOB_ASIDE -> setJobAsideForOwnerFar(worker);
            case STOP_JOB_FOR_GOOD -> oneTick(worker, this::stopJobForOwnerFar);
            case CARRY_ON -> oneTick(worker, current::work);
            // No other answer comes for this event with an errand in hand (CompanionEventsTest walks every state). Were
            // one to come, it goes to the route as it is (row 14), and the errand's own rule decides, as on row 3a.
            default -> {
                escalate.escalated(decision, Escalation.Raised.of(Event.OWNER_FAR));
                oneTick(worker, current::work);
            }
        }
    }

    /**
     * The errand in hand gets its tick, or is stopped on it: {@code step} does which, and gives how the errand ended if
     * it did. What follows is the same for both.
     */
    private void oneTick(Worker worker, Function<Worker, Optional<EventDetail.GoalFinished>> step) {
        Optional<EventDetail.GoalFinished> ended;
        try {
            ended = step.apply(worker);
        } catch (RuntimeException broken) {
            if (current.threw()) {
                stopForGoingWrong(worker, broken);
            }
            throw broken;
        }
        current.ranClean();
        if (ended.isPresent()) {
            errandEnded(worker, ended.get());
        } else if (!afterThePlot.isEmpty() && !waitsForSeed()) {
            // The seed is back.
            carryOutWhatWaits();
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
     * With no errand in hand: works off the backlog, if it is doing so. This carries out E-06 rows 5 and 5a over the
     * ticks after an errand ended: each tick asks the table, by where the owner is now, and does what it answers.
     */
    public void idle() {
        Worker worker = currentWorker.get();
        if (!workingOffBacklog) {
            return;
        }
        if (backlog.isEmpty()) {
            workingOffBacklog = false;
            return;
        }
        switch (ask(Event.ERRAND_ENDED)) {
            case TAKE_UP_OLDEST_NEAR -> {
                tellOutOfRange(false);
                takeUpOldestNear(worker);
            }
            case WAIT_FOR_OWNER_NEAR -> tellOutOfRange(false);
            // No other answer comes while a job waits and no new errand does (CompanionEventsTest). Were one to come,
            // nothing is taken up or told, and the table is not asked again until the next errand ends.
            default -> workingOffBacklog = false;
        }
    }

    public void pause() {
        current.pause(currentWorker.get());
    }

    /**
     * {@code /companion resume}: back to the waiting jobs, the oldest near the owner first. Each job too far away that is
     * named beside the one taken up is one {@code told_out_of_range}; with none taken up, those lines are the outcome's own.
     * Behind a follow or hold that waits for a seed it waits its turn.
     */
    public WorkOutcome resume() {
        return waitsForSeed()
                ? waitBehind(this::backToWaitingJobs, "go back to their waiting jobs")
                : backToWaitingJobs();
    }

    private WorkOutcome backToWaitingJobs() {
        Worker worker = currentWorker.get();
        if (backlog.isEmpty()) {
            tellOwner(lines.nothingWaits());
            return WorkOutcome.of(Outcome.NOTHING_WAITING);
        }
        workingOffBacklog = true;
        if (hasErrand()) {
            tellOwner(lines.busyWith(current.inHand().orElseThrow()));
            return WorkOutcome.of(Outcome.BUSY);
        }
        int toldOutOfRange = tellOutOfRange(true);
        if (!takeUpOldestNear(worker)) {
            return WorkOutcome.of(Outcome.WAITING_OUT_OF_RANGE);
        }
        return new WorkOutcome(Outcome.RESUMED, Collections.nCopies(toldOutOfRange, Effect.TOLD_OUT_OF_RANGE));
    }

    /** {@code /companion backlog}: what waits, oldest first, with the place of any piece of work left half done. */
    @Override
    public void tellBacklog() {
        Optional<Errand.PartDone> unit = current.inHand().flatMap(Errand::partDone);
        if (backlog.isEmpty() && next == null) {
            tellOwner(lines.nothingWaits());
            return;
        }
        if (!backlog.isEmpty()) {
            lines.backlog(backlog.waiting()).forEach(this::tellOwner);
        }
        if (next != null && unit.isPresent()) {
            tellOwner(lines.nextAfterUnit(next, unit.get()));
        }
    }

    /**
     * {@code /companion drop}: forgets every waiting job, and names each piece of work nothing will finish now. While a
     * follow or hold waits for a seed it forgets nothing, and the owner is told to ask again: which jobs will wait is
     * not known before what was asked is carried out.
     */
    @Override
    public boolean drop() {
        if (waitsForSeed()) {
            tellOwner(lines.dropAfterPlot(current.inHand().orElseThrow().partDone().orElseThrow()));
            return false;
        }
        List<WaitingJob> forgotten = backlog.clear();
        if (forgotten.isEmpty()) {
            tellOwner(lines.nothingWaits());
            return false;
        }
        say.accept("backlog dropped: " + forgotten.size() + " waiting");
        tellOwner(lines.dropped(forgotten));
        return true;
    }

    /**
     * They died (the Book of Life's design, section 4; the owner, 2027-01-01: "it will keep going"). What they were at
     * goes on by itself after every death, by rows 5 and 5a: it is put first on the backlog, as it is, and the backlog is
     * worked off. An errand that waited for the unit in hand goes before that unit's job, as it does when the unit is
     * done. A follow or hold that waited for a seed is obeyed now, so its job waits until the owner says so, as it would
     * have. With nothing in hand nothing changes: what was set aside for an order stays aside. A job that throws as it is
     * put down is kept all the same; what was thrown goes on to the caller.
     */
    public void died() {
        onTheWayBack = true;
        TickParts steps = new TickParts();
        steps.run(this::carryOutWhatWaits);
        Worker worker = currentWorker.get();
        current.takeOut().ifPresent(job -> {
            keepOverTheDeath(job, worker);
            steps.run(() -> job.pause(worker));
        });
        if (next != null) {
            keepOverTheDeath(next, worker);
            next = null;
        }
        steps.finish();
    }

    private void keepOverTheDeath(Errand job, Worker worker) {
        backlog.putFirst(WaitingJob.keptOverADeath(job, worker.body().getLocation()));
        workingOffBacklog = true;
        say.accept("errand kept over the death: " + job.name());
    }

    /**
     * After a death, until they are near their owner for the first time: they come back at home, which may be far off, and
     * a job begun or taken up there would be set aside at once for a far owner (row 2), and not go on by itself. Ask it
     * before {@link #idle} and {@link #work} on each tick alive; while it is true they only walk to their owner
     * ({@link #walksBackToItsOwner}), follow or hold.
     */
    public boolean isOnTheWayBack() {
        onTheWayBack = onTheWayBack && WorkArea.ownerIsFar(currentWorker.get());
        return onTheWayBack;
    }

    /**
     * On the way back with a job to go on with or a new one in hand: they walk to their owner also if they are on hold,
     * or nothing of it would ever be done. Without one, as after a hold typed or the job dropped meanwhile, their order
     * says what they do.
     */
    public boolean walksBackToItsOwner() {
        return onTheWayBack && (hasErrand() || workingOffBacklog && !backlog.isEmpty());
    }

    /**
     * The companion is made fresh, or its owner leaves: the errand in hand ends early and nothing waits, a
     * follow or hold that waited for a seed included. What waits is forgotten first: an errand that throws as it is put
     * down must not carry an order, or a job, over a putting away. What was thrown goes on to the caller.
     */
    public void forgetAll() {
        onTheWayBack = false;
        next = null;
        afterThePlot.clear();
        workingOffBacklog = false;
        List<WaitingJob> forgotten = backlog.clear();
        TickParts steps = new TickParts();
        steps.run(() -> current.endEarly(currentWorker.get()));
        if (!forgotten.isEmpty()) {
            steps.run(() -> say.accept("backlog cleared: " + forgotten.size() + " waiting"));
        }
        steps.finish();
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
        if (takesOn(weighed) && !waitsForSeed() && !hasRoomForANewErrand()) {
            // Whoever asked refuses it now, by the same rule of the room.
            answers.triagedAndRefused(weighed);
        } else {
            answers.triaged(weighed);
        }
        return weighed;
    }

    /** E-06 row 2: the job is set aside, with any errand that waited for it; nothing takes them up by itself. */
    private void setJobAsideForOwnerFar(Worker worker) {
        setAsideOrStop(worker, lines::setAsideOwnerFar);
        setAsideNext(worker);
        workingOffBacklog = false;
        carryOutWhatWaits();
    }

    /**
     * E-06 row 3: the job is stopped for good, by the errand's own stop for a far owner, with its stop line and tally.
     * Only the gathering errands can be mid-unit, and both have one, so in play no other is stopped here; one without
     * is ended here, and its owner told. Empty if the errand could not stop on this tick.
     */
    private Optional<EventDetail.GoalFinished> stopJobForOwnerFar(Worker worker) {
        Errand stopped = current.inHand().orElseThrow();
        return switch (stopped.stopForOwnerFar(worker)) {
            case STOPPED -> Optional.of(current.finished());
            case NOT_NOW -> Optional.empty();
            case NONE_OF_ITS_OWN -> {
                tellOwner(lines.stoppedOwnerFar(stopped));
                current.endEarly(worker);
                yield Optional.of(new EventDetail.GoalFinished(stopped.name(), EventDetail.ReasonCode.OWNER_FAR,
                        lines.ownerIsFar(), stopped.progress()));
            }
        };
    }

    /**
     * The event ERRAND_ENDED, raised once each time an errand ends by its own tick or is stopped for a far owner (E-06
     * rows 4 to 6), and asked again by {@link #idle} while the backlog is worked off. A full pack's ending is followed
     * by the owner's full-pack line first, whatever the table answers: its stop line has just been told (the loop
     * contract, W4: the line follows the stop line). A follow or hold that waited for the plot, the
     * first in line, is obeyed before the table is asked, so that the errand that waited is set aside; what was asked
     * after it comes after the table's answer. Each step is carried out whether or not one before it threw, as in
     * {@link #carryOutWhatWaits}: with no errand in hand, nothing would come back for what is left.
     */
    private void errandEnded(Worker worker, EventDetail.GoalFinished ended) {
        TickParts steps = new TickParts();
        steps.run(() -> answers.jobEnded(ended));
        if (ended.reasonCode() == EventDetail.ReasonCode.PACK_FULL) {
            steps.run(worker.fullPack()::tell);
        }
        boolean obeyed = !afterThePlot.isEmpty();
        if (obeyed) {
            steps.run(afterThePlot.remove());
        }
        steps.run(() -> carryOutTheTablesAnswer(worker, ended, obeyed));
        steps.run(this::carryOutWhatWaits);
        steps.finish();
    }

    private void carryOutTheTablesAnswer(Worker worker, EventDetail.GoalFinished ended, boolean obeyed) {
        CompanionEvents.Decision decision = ask(Event.ERRAND_ENDED);
        switch (decision) {
            case START_NEXT -> startNext(worker);
            // Rows 5 and 5a are carried out on the idle ticks that follow, each asking the table again (idle()).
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

    /**
     * Of each waiting job too far away the owner hears once, or always if they asked. A line that could not be told
     * counts as that once: tried again it would fail, and be logged, on every idle tick. {@code /companion resume} and
     * {@code /companion backlog} tell it whenever the owner asks. Returns how many they were told of.
     */
    private int tellOutOfRange(boolean asked) {
        int told = 0;
        for (WaitingJob job : backlog.waiting()) {
            if (!job.isNear(owner) && (asked || !job.ownerToldWhereItWaits())) {
                tellOwner(lines.waitsOutOfRange(job, owner.location()));
                job.noteOwnerToldWhereItWaits();
                told++;
            }
        }
        return told;
    }

    /** Takes up the oldest waiting job near the owner. False, and nothing done, if none is near them. */
    private boolean takeUpOldestNear(Worker worker) {
        Optional<WaitingJob> taken = backlog.takeOldest(job -> job.isNear(owner));
        taken.ifPresent(job -> {
            current.takeUp(job.errand(), worker);
            tellOwner(lines.backTo(job.errand()));
        });
        if (backlog.isEmpty()) {
            workingOffBacklog = false;
        }
        return taken.isPresent();
    }

    /**
     * The job in hand goes on the backlog, and the owner hears how. With the backlog full it ends early instead,
     * as every errand did before triage, and the owner hears what is left unfinished. Returns which of the two it was.
     */
    private Effect setAsideOrStop(Worker worker, Function<Errand, String> tellingHow) {
        if (!backlog.hasRoomFor(1)) {
            Errand stopped = current.inHand().orElseThrow();
            tellOwner(lines.stoppedForGood(stopped));
            answers.jobEnded(new EventDetail.GoalFinished(stopped.name(), EventDetail.ReasonCode.OTHER,
                    "no place left on the backlog", stopped.progress()));
            current.endEarly(worker);
            return Effect.JOB_STOPPED;
        }
        Errand aside = current.setAside(worker);
        backlog.add(new WaitingJob(aside, worker.body().getLocation()));
        tellOwner(tellingHow.apply(aside));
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
            tellOwner(lines.setAsideForAnErrand(waiting));
            return Optional.of(Effect.WAITING_ERRAND_SET_ASIDE);
        }
        say.accept("errand dropped: " + waiting.name());
        tellOwner(lines.backlogFull(allThatWait()));
        return Optional.of(Effect.WAITING_ERRAND_DROPPED);
    }
}
