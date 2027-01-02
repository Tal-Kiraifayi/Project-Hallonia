package dev.hallonia.spike.core.loop;

import dev.hallonia.spike.core.CompanionEvents;
import dev.hallonia.spike.core.KnownError;
import dev.hallonia.spike.core.Presence;
import dev.hallonia.spike.core.Triage;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.concurrent.locks.Condition;
import java.util.concurrent.locks.ReentrantLock;
import java.util.function.BooleanSupplier;
import java.util.function.Supplier;
import java.util.stream.Stream;

/**
 * The AI loop's core: the companions it knows, their versions and queues, whether an AI is attached or gone, the four
 * tools, E-06 row 13's interval (S0.2.3) and the gone-after time (S0.2.4), both read by the game's clock
 * ({@link LoopGame#now}). The game calls the notices on its main server thread; the listener calls the tools on threads
 * of its own, which never touch the game (loop contract, section 6, "Threads"): what a tool needs of the game is handed
 * to the main server thread. One lock guards everything here; a wait call blocks on it with the wait timer as its
 * limit, and lets it go while the main server thread works for it.
 *
 * <p>The decision log (contract, section 5; S0.2.5): each line is made here, with the lock held, in the step that does
 * what it records, with the time read then, and handed to the game at once ({@link LoopGame#log}). So the lines come in
 * the order things happened, and each is made once.
 */
public final class Loop {
    /** Who is asked with no AI, for every event but a {@code no_row_matches}. */
    private static final Escalation.Asked NOBODY = new Escalation.Asked.Nobody();

    private final LoopGame game;
    private final int queueLength;
    private final Duration waitLimit;
    private final HandOff handOff;
    private final Duration handOffLimit;
    private final Duration nudgeInterval;
    private final Duration goneAfter;
    private final Duration leaveAfter;
    /** Contract N16: how many tool calls are served before the loop that makes them is ended. */
    private final CallLimit callLimit;
    private final ReentrantLock lock = new ReentrantLock();
    private final Condition changed = lock.newCondition();
    /** Counts the signals sent on {@link #changed}: a wait tells a real one from a time-out or a spurious wake. */
    private long signals;
    private final Map<String, TrackedCompanion> companions = new HashMap<>();
    /** Why the owners on the server with no companion have none, by key, the latest told last ({@link #didNotCome}). */
    private final Map<String, KnownError> withNobody = new LinkedHashMap<>();
    private long companionsMade;
    private long latestWait;
    private int openWaits;
    /** Contract, section 4; see {@link #isAttached}. */
    private boolean attached;
    /**
     * When E-06 row 13's interval last started: at attach, at each event delivered and at each timer made; null until the
     * AI attaches. One interval, for the companion the calls act on (the Epic 0 design, S0.2.3).
     */
    private Instant nudgeFrom;
    /** When the last {@code wait_for_event} call arrived; "gone" by the clock counts from it (contract, section 4). */
    private Instant lastWaitArrived;
    /**
     * When the AI app was last heard from, on the monotonic clock ({@link #clock}, so a jump of the wall clock
     * cannot make a companion leave early): the latest arrival of any message the endpoint read, a wait call and a
     * {@code stop} included ({@link #heardFrom}). The leaving of {@link #askWhetherToLeave} counts from it.
     */
    private long lastContactNanos;
    /**
     * The companion the AI drove as it went gone, who leaves if it stays away ({@link #askWhetherToLeave}); null if it
     * drove none, if the AI attached again, or once they have left. Compared by instance, so a companion made after the
     * AI went (a fresh one) is never taken for them.
     */
    private TrackedCompanion toLeave;
    /**
     * The one candidate last seen since the AI attached: whom it drives, or drove before their owner went for a second
     * login, when nobody is a candidate. Noted as it attaches, at each event delivered and once a second, so that an
     * owner who goes for a second login between two of the seconds changes nothing. Null if there was none yet, or more
     * than one.
     */
    private TrackedCompanion lastDriven;
    /** What contacts asked for while a companion was put away, not yet carried out ({@link #askWhetherToReturn}). */
    private final List<ReturnRequest> returnRequests = new ArrayList<>();
    /** Changes to gone not yet carried out on the main server thread ({@link #askWhetherGone}). */
    private final List<Going> toCarryOut = new ArrayList<>();
    /**
     * The app's name and version from its last {@code initialize}, for the log's {@code attached} line; null until one.
     */
    private Map<String, Object> lastClient;

    /** The game is carrying out an order of the AI's, not one typed. The main server thread's only. */
    private boolean carriesOutAnAiOrder;

    /** The monotonic clock every duration counted here runs on ({@link LoopClock}). */
    private final LoopClock clock;

    /** With the nudge interval at its default (open point e). */
    public Loop(LoopGame game, int queueLength, Duration waitLimit, Duration handOffLimit) {
        this(game, queueLength, waitLimit, handOffLimit, LoopSettings.DEFAULTS.nudgeInterval());
    }

    /** With the gone-after time at its default (contract N3). */
    public Loop(LoopGame game, int queueLength, Duration waitLimit, Duration handOffLimit, Duration nudgeInterval) {
        this(game, queueLength, waitLimit, handOffLimit, nudgeInterval, LoopSettings.DEFAULTS.goneAfter());
    }

    public Loop(LoopGame game, int queueLength, Duration waitLimit, Duration handOffLimit, Duration nudgeInterval,
                Duration goneAfter) {
        this(game, queueLength, waitLimit, handOffLimit, nudgeInterval, goneAfter, LoopSettings.DEFAULTS.leaveAfter());
    }

    /** With the leave-after time given, and the system's clock. */
    public Loop(LoopGame game, int queueLength, Duration waitLimit, Duration handOffLimit, Duration nudgeInterval,
                Duration goneAfter, Duration leaveAfter) {
        this(game, queueLength, waitLimit, handOffLimit, nudgeInterval, goneAfter, leaveAfter, LoopClock.system());
    }

    /**
     * With every time given: the leave-after time is {@code ai-loop.leave-after-seconds} (contract N15). The one
     * {@link LoopClock} is the clock of every duration counted here: the wait timer, the hand-off limit, the retry
     * interval and the count of leaving. A test moves it and waits for nothing.
     */
    public Loop(LoopGame game, int queueLength, Duration waitLimit, Duration handOffLimit, Duration nudgeInterval,
                Duration goneAfter, Duration leaveAfter, LoopClock clock) {
        this(game, queueLength, waitLimit, handOffLimit, nudgeInterval, goneAfter, leaveAfter,
                LoopSettings.DEFAULTS.callsPerLoop(), clock);
    }

    /** As above, with {@code ai-loop.calls-per-loop} given (contract N16). */
    public Loop(LoopGame game, int queueLength, Duration waitLimit, Duration handOffLimit, Duration nudgeInterval,
                Duration goneAfter, Duration leaveAfter, int callsPerLoop, LoopClock clock) {
        this.leaveAfter = leaveAfter;
        this.clock = clock;
        this.game = game;
        this.queueLength = queueLength;
        this.waitLimit = waitLimit;
        this.handOff = new HandOff(game, handOffLimit, clock);
        this.handOffLimit = handOffLimit;
        this.nudgeInterval = nudgeInterval;
        this.goneAfter = goneAfter;
        this.callLimit = new CallLimit(callsPerLoop, goneAfter);
    }

    /** With the settings, and the one clock given ({@link LoopClock}). */
    public Loop(LoopGame game, LoopSettings settings, LoopClock clock) {
        this(game, settings.queueLength(), settings.waitLimit(), HandOff.LIMIT, settings.nudgeInterval(),
                settings.goneAfter(), settings.leaveAfter(), settings.callsPerLoop(), clock);
    }

    public static Loop of(LoopGame game, LoopSettings settings) {
        return of(game, settings, LoopClock.system());
    }

    /** As above, with the one clock given ({@link LoopClock}); a check that moves time moves this. */
    public static Loop of(LoopGame game, LoopSettings settings, LoopClock clock) {
        return new Loop(game, settings, clock);
    }

    // ---- what the game tells the loop, on the main server thread ----

    /**
     * A companion was made (their owner joined, or {@code /companion fresh}). Returns their id, new in this server
     * run. One the loop still knew under the same key has their queued events dropped first, each with its line.
     */
    public String companionMade(String key, DecisionLines.Made why) {
        lock.lock();
        try {
            Instant now = game.now();
            writeHeldBack();
            TrackedCompanion replaced = companions.remove(key);
            if (replaced != null) {
                logDrops(now, key, replaced.queue().clear(), DecisionLines.Dropped.COMPANION_ENDED);
            }
            withNobody.remove(key);
            companionsMade++;
            String id = String.valueOf(companionsMade);
            companions.put(key, new TrackedCompanion(key, id, queueLength));
            log(DecisionLines.companionMade(now, key, why));
            signalChange();
            return id;
        } finally {
            lock.unlock();
        }
    }

    /**
     * A companion the loop knows already is a candidate again, as when their owner's second login has joined: an open
     * wait call looks again at once, not when its timer runs out. Call after {@link LoopGame#candidates} has it.
     */
    public void companionIsBack() {
        lock.lock();
        try {
            signalChange();
        } finally {
            lock.unlock();
        }
    }

    /**
     * A companion left by themselves and is put away: known as before, their version and what they were delivered kept,
     * and no candidate until {@link #companionCameBack}. The loop marked them when it had them leave
     * ({@link #askWhetherToLeave}); this holds however they came to be put away.
     *
     * @param number the session's number of this putting away: a contact of the AI app that comes while they are put
     *     away asks for their return by it ({@link #heard})
     */
    public void companionPutAway(String key, long number) {
        lock.lock();
        try {
            TrackedCompanion companion = companions.get(key);
            if (companion != null) {
                companion.setPutAway(number);
                signalChange();
            }
        } finally {
            lock.unlock();
        }
    }

    /**
     * A companion put away is brought back. In this order, in one step: the version is raised, so that an order decided
     * before they left is refused as stale, then they are a candidate again and an open wait call looks again. Nothing
     * is queued for one who is away, but what a check or test put there is dropped as by a typed order.
     */
    public void companionCameBack(String key) {
        List<QueuedEvent> dropped;
        lock.lock();
        try {
            TrackedCompanion companion = companions.get(key);
            if (companion == null || !companion.isAway()) {
                return;
            }
            // The transition first, whatever a snapshot or the log may do after it: version, then a candidate again.
            dropped = raiseVersion(key, false);
            companion.setHere();
            returnRequests.removeIf(request -> request.key().equals(key));
            companion.setNoticeDue(true);
            signalChange();
        } finally {
            lock.unlock();
        }
        try {
            lock.lock();
            try {
                logDrops(game.now(), key, dropped, DecisionLines.Dropped.TYPED_ORDER);
            } finally {
                lock.unlock();
            }
        } catch (RuntimeException logFailed) {
            // The return has happened; a line that cannot be written changes nothing of it.
        }
        queueTheNotice(key);
    }

    /**
     * The one telling of a return ({@code returned}), made with a snapshot taken now and delivered with another taken
     * as it is sent. If the snapshot cannot be taken, or the companion is gone, the notice stays due and is tried
     * again at the next {@link #askWhetherToReturn}; it is also due again if an AI going away dropped it unsent (N7).
     * Main thread.
     */
    private void queueTheNotice(String key) {
        try {
            if (!noticeIsDue(key)) {
                return;
            }
            Optional<Taken> taken = taken(key);
            lock.lock();
            try {
                taken.ifPresent(made -> {
                    if (made.companion().noticeDue() && !made.companion().isAway()) {
                        queue(made, new EventDetail.Returned(), NOBODY);
                    }
                });
                signalChange();
            } finally {
                lock.unlock();
            }
        } catch (RuntimeException notNow) {
            // Tried again at the next second; the return itself has happened.
        }
    }

    private boolean noticeIsDue(String key) {
        lock.lock();
        try {
            TrackedCompanion companion = companions.get(key);
            return companion != null && companion.noticeDue() && !companion.isAway();
        } finally {
            lock.unlock();
        }
    }

    private boolean isAway(String key) {
        lock.lock();
        try {
            TrackedCompanion companion = companions.get(key);
            return companion != null && companion.isAway();
        } finally {
            lock.unlock();
        }
    }

    /**
     * An owner joined and has no companion, for this reason. While there is no companion to act on, the answers that say
     * so give it, the latest told, until one is made for that owner or {@link #leftWithNobody}. No open wait call is
     * woken, so nobody asks in a fast loop.
     */
    public void didNotCome(String key, KnownError why) {
        lock.lock();
        try {
            withNobody.remove(key);
            withNobody.put(key, why);
        } finally {
            lock.unlock();
        }
    }

    /** The owner {@link #didNotCome} was told of has left. */
    public void leftWithNobody(String key) {
        lock.lock();
        try {
            withNobody.remove(key);
        } finally {
            lock.unlock();
        }
    }

    /** This answer that there is no companion, with the reason if the game told one. */
    private Map<String, Object> becauseNobodyCame(Map<String, Object> answer) {
        lock.lock();
        try {
            return Answers.because(answer, withNobody.values().stream().reduce((earlier, later) -> later));
        } finally {
            lock.unlock();
        }
    }

    /**
     * A companion ended: their queued events are dropped and returned, and an open wait call answers {@code
     * session_ended}. The log has its {@code companion_ended} line, then a line for each event dropped (contract,
     * section 6).
     */
    public List<QueuedEvent> companionEnded(String key, DecisionLines.Ended why) {
        lock.lock();
        try {
            writeHeldBack();
            TrackedCompanion ended = companions.remove(key);
            signalChange();
            if (ended == null) {
                return List.of();
            }
            Instant now = game.now();
            List<QueuedEvent> dropped = ended.queue().clear();
            log(DecisionLines.companionEnded(now, key, why));
            logDrops(now, key, dropped, DecisionLines.Dropped.COMPANION_ENDED);
            return dropped;
        } finally {
            lock.unlock();
        }
    }

    /**
     * For the unit tests and the headless checks only, which put events on the queue directly: makes an event for this
     * companion, with its version and a snapshot taken now, and puts it on its queue, whether or not an AI drives the
     * companion. Public because the checks are in the plugin's package. The game raises with {@link #raiseIfDriven}.
     * Call on the main server thread. Empty if the loop knows no such companion, or no snapshot could be taken.
     */
    public Optional<QueueChange> raise(String key, EventDetail detail) {
        return raise(key, detail, NOBODY);
    }

    /**
     * As {@link #raise(String, EventDetail)}, with who is asked should an AI go before the event is delivered
     * ({@code withNoAi}, kept with the queued event and never sent; contract N7): only a {@code no_row_matches} has one.
     *
     * @throws IllegalArgumentException if {@code withNoAi} asks the AI
     */
    public Optional<QueueChange> raise(String key, EventDetail detail, Escalation.Asked withNoAi) {
        checkWithNoAi(withNoAi);
        Optional<Taken> taken = taken(key);
        lock.lock();
        try {
            return taken.flatMap(made -> queue(made, detail, withNoAi));
        } finally {
            lock.unlock();
        }
    }

    /**
     * For an event that is the AI's to answer (a row the table escalates, or the owner's request): made only if an AI
     * drives the companion when the event is queued, judged under the same lock that queues it. So an AI that goes
     * meanwhile, by {@code stop} on the listener's thread, leaves nothing queued for the next one to attach (N7: "the
     * first event the AI gets is a new one"). A {@code no_row_matches} not queued for that reason goes where row 14
     * sends it with no AI, since row 14 is escalated, never dropped (contract, section 6). Call on the main server
     * thread.
     */
    public Optional<QueueChange> raiseIfDriven(String key, EventDetail detail) {
        return raiseIfDriven(key, detail, NOBODY);
    }

    /** As {@link #raiseIfDriven(String, EventDetail)}, for what {@link Escalation#whoIsAsked} said the AI is asked. */
    public Optional<QueueChange> raiseIfDriven(String key, Escalation.Asked.TheAi asked) {
        return raiseIfDriven(key, asked.event(), asked.withNoAi());
    }

    /**
     * As {@link #raiseIfDriven(String, EventDetail)}, with who is asked when no AI drives the companion ({@code
     * withNoAi}, as for {@link #raise(String, EventDetail, Escalation.Asked)}).
     *
     * @throws IllegalArgumentException if {@code withNoAi} asks the AI
     */
    public Optional<QueueChange> raiseIfDriven(String key, EventDetail detail, Escalation.Asked withNoAi) {
        checkWithNoAi(withNoAi);
        Optional<Taken> taken = taken(key);
        boolean driven;
        Optional<QueueChange> queued;
        lock.lock();
        try {
            driven = drives(key);
            queued = driven ? taken.flatMap(made -> queue(made, detail, withNoAi)) : Optional.empty();
        } finally {
            lock.unlock();
        }
        if (!driven && tracked(key) != null && detail instanceof EventDetail.NoRowMatches
                && withNoAi instanceof Escalation.Asked.TheOwner owner) {
            askOwner(key, owner);
        }
        return queued;
    }

    private static void checkWithNoAi(Escalation.Asked withNoAi) {
        Objects.requireNonNull(withNoAi, "withNoAi");
        if (withNoAi instanceof Escalation.Asked.TheAi) {
            throw new IllegalArgumentException("with no AI, row 14 cannot ask the AI");
        }
    }

    /** A companion the loop knows and a snapshot of them taken now, outside the lock; empty if either is missing. */
    private Optional<Taken> taken(String key) {
        TrackedCompanion companion = tracked(key);
        if (companion == null) {
            return Optional.empty();
        }
        return game.snapshot(key).map(snapshot -> new Taken(companion, snapshot));
    }

    /**
     * With the lock held: the event made with the companion's version and the snapshot, and offered to their queue;
     * empty if the companion ended or was made fresh since the snapshot was taken.
     */
    private Optional<QueueChange> queue(Taken taken, EventDetail detail, Escalation.Asked withNoAi) {
        TrackedCompanion companion = taken.companion();
        if (companions.get(companion.key()) != companion) {
            return Optional.empty();
        }
        Instant now = game.now();
        QueuedEvent event =
                new QueuedEvent(companion.nextEventId(), detail, now, companion.version(), taken.snapshot(), withNoAi);
        if (detail.needsFreshSnapshot()) {
            event.markForRefresh();
        }
        QueueChange change = companion.queue().offer(event);
        if (detail instanceof EventDetail.Returned) {
            companion.setNoticeDue(false);
        }
        if (change.queued() || change.droppedAsItArrived()) {
            // Made, whether queued or dropped as it arrived: its event_made line first (S0.2.5, criterion 8).
            log(DecisionLines.eventMade(now, companion.key(), event));
        }
        logDrops(now, companion.key(), change.dropped(), DecisionLines.Dropped.QUEUE_FULL);
        if (detail.kind() == EventKind.TIMER) {
            // Made, whether queued or merged into a queued one: the interval starts again (the Epic 0 design, S0.2.3).
            nudgeFrom = now;
        }
        signalChange();
        return Optional.of(change);
    }

    private record Taken(TrackedCompanion companion, Snapshot snapshot) {
    }

    /**
     * An order the owner gave in the game was taken on and raised the version (S0.2.2 calls this). Returns the events
     * it dropped. The log has its {@code order_typed} line, with the version after it, then a line for each event
     * dropped; many in a minute are counted in one line ({@link TypedOrderPace}).
     */
    public List<QueuedEvent> typedOrderRaisedVersion(String key, TypedOrder order) {
        lock.lock();
        try {
            TrackedCompanion companion = companions.get(key);
            if (companion == null) {
                return List.of();
            }
            List<QueuedEvent> dropped = raiseVersion(key, false);
            Instant now = game.now();
            logTyped(now, companion, order);
            logDrops(now, key, dropped, DecisionLines.Dropped.TYPED_ORDER);
            return dropped;
        } finally {
            lock.unlock();
        }
    }

    /**
     * The owner typed {@code come} for a companion who had left by themselves, and that brought them back. Its {@code
     * order_typed} line, with the version as the return has raised it: call after {@link #companionCameBack}. It raises
     * nothing itself, so that one {@code come} is one version (contract, section 6).
     */
    public void typedReturn(String key, TypedOrder order) {
        lock.lock();
        try {
            TrackedCompanion companion = companions.get(key);
            if (companion != null) {
                logTyped(game.now(), companion, order);
            }
        } finally {
            lock.unlock();
        }
    }

    /** With the lock held: the order's line, now or held back and counted. */
    private void logTyped(Instant now, TrackedCompanion companion, TypedOrder order) {
        companion.typedOrders().lineFor(now, companion.key(), order, companion.version()).ifPresent(this::log);
    }

    /** Raises the version and does to queued events what section 6 says; returns those it dropped. Writes no line. */
    private List<QueuedEvent> raiseVersion(String key, boolean byTheAi) {
        lock.lock();
        try {
            TrackedCompanion companion = companions.get(key);
            if (companion == null) {
                return List.of();
            }
            companion.raiseVersion();
            List<QueuedEvent> dropped = byTheAi ? companion.queue().afterAiOrder() : companion.queue().afterTypedOrder();
            signalChange();
            return dropped;
        } finally {
            lock.unlock();
        }
    }

    // ---- the tools, on the listener's threads ----

    /** {@code wait_for_event} (contract, sections 1 and 6). Blocks for at most the wait timer. */
    public Map<String, Object> waitForEvent() {
        lock.lock();
        try {
            long arrivedNanos = clock.nanos();
            if (!callLimit.serves(arrivedNanos)) {
                return endedAtTheCallLimit();
            }
            long ticket = ++latestWait;
            openWaits++;
            Instant arrived = game.now();
            lastWaitArrived = arrived;
            // The arrival was counted, and asked for a return, by heardFrom; this only moves the time on.
            lastContactNanos = arrivedNanos;
            if (!attached) {
                attached = true;
                callLimit.startsWithThisCall();
                toLeave = null;
                lastDriven = null;
                noteWhoIsDriven(candidates());
                nudgeFrom = arrived;
                log(DecisionLines.attached(arrived, theOneCandidate(), lastClient));
            }
            signalChange();
            try {
                return waitAs(ticket);
            } finally {
                openWaits--;
            }
        } finally {
            lock.unlock();
        }
    }

    /**
     * {@code stop} (contract, section 1): marks an attached AI gone at once (section 4), and answers {@code stopped}.
     * The companion stays and keeps their last order (N10). Called when no AI is attached, gone or never attached,
     * it answers the same, and the count of leaving ends if one runs (N15): an AI gone by silence that stops after all
     * leaves the companion here. Nothing else happens. A wait call open meanwhile is left alone: it answers as its
     * timer says, and does not attach the AI again. What going away tells the owner is told on the main server thread,
     * at the next {@link #askWhetherGone}. It is answered past the limit of calls too, at once, and ends the count (N16).
     */
    public Map<String, Object> stop() {
        lock.lock();
        try {
            callLimit.ends();
            lastContactNanos = clock.nanos();
            toLeave = null;
            if (attached) {
                goAway(WentAway.Why.STOP, game.now());
            }
        } finally {
            lock.unlock();
        }
        return Answers.stopped();
    }

    /**
     * With the lock held, for a call that came past {@code ai-loop.calls-per-loop} (contract, N16). The first makes an
     * attached AI gone, as its own {@code stop} would: the companion stays and keeps their last order (N10). A wait call
     * open meanwhile is left alone, as by a {@code stop}.
     *
     * <p>The lock is let go while the call waits: {@code session_ended}, once the wait timer has run out and not before,
     * whatever happens meanwhile. So a loop that does not listen to the answer makes no fast loop, as with the answers
     * of {@link #timerRanOut}.
     */
    private Map<String, Object> endedAtTheCallLimit() {
        if (attached) {
            goAway(WentAway.Why.CALL_LIMIT, game.now());
        }
        long deadline = clock.nanos() + waitLimit.toNanos();
        long left = waitLimit.toNanos();
        while (left > 0L) {
            try {
                changed.awaitNanos(clock.waitSlice(left));
            } catch (InterruptedException stopping) {
                // The listener is stopping with the server: whatever is answered here is not sent.
                Thread.currentThread().interrupt();
                break;
            }
            left = deadline - clock.nanos();
        }
        callLimit.answeredUnserved(clock.nanos());
        return Answers.sessionEnded();
    }

    /**
     * For the tools that are not a wait: the held answer if their loop is past its limit of calls, else empty.
     *
     * @param servedPastTheLimit asked with the lock held, only past the limit: whether this call is served all the same
     */
    private Optional<Map<String, Object>> endedByTheCallLimitUnless(BooleanSupplier servedPastTheLimit) {
        lock.lock();
        try {
            return callLimit.serves(clock.nanos()) || servedPastTheLimit.getAsBoolean()
                    ? Optional.empty()
                    : Optional.of(endedAtTheCallLimit());
        } finally {
            lock.unlock();
        }
    }

    /**
     * With the lock held: whether the order answers the event its loop was handed last and has not answered. Such an
     * order is served past the limit too, or what the owner asked for last would be lost with nobody told (N16). Once:
     * the event is answered by it, and past the limit no other is delivered.
     */
    private boolean isForTheEventInHand(GiveOrderCall call) {
        List<TrackedCompanion> found = candidates();
        return found.size() == 1 && found.getFirst().hasInHand(call.eventId());
    }

    /**
     * Section 4's "gone", asked once a second on the main server thread with the game's time, as row 13's question is.
     * An attached AI is gone by the clock when no wait call is open and none has arrived for
     * {@code ai-loop.gone-after-seconds} (N3), at that limit and not before. Then every change to gone since the last
     * ask, by either cause, is carried out ({@link #carryOut}).
     *
     * @param now the time to judge by, the game's ({@link LoopGame#now})
     * @return each change carried out, with what the decision log needs (S0.2.5)
     */
    public List<WentAway> askWhetherGone(Instant now) {
        List<Going> due;
        lock.lock();
        try {
            if (attached) {
                noteWhoIsDriven(candidates());
            }
            if (attached && openWaits == 0 && !now.isBefore(lastWaitArrived.plus(goneAfter))) {
                // The time passed in decides; the lines take the clock read here, under the lock, so no line another
                // thread wrote while this one waited for the lock has a later time (S0.2.5: t never goes back).
                goAway(WentAway.Why.NO_CALL, game.now());
            }
            due = List.copyOf(toCarryOut);
            toCarryOut.clear();
        } finally {
            lock.unlock();
        }
        due.forEach(this::carryOut);
        return due.stream().map(Going::wentAway).toList();
    }

    /** With the lock held. Nobody found changes nothing: a companion is no candidate while its owner logs in again. */
    private void noteWhoIsDriven(List<TrackedCompanion> found) {
        if (!found.isEmpty()) {
            lastDriven = found.size() == 1 ? found.getFirst() : null;
        }
    }

    /**
     * The change from attached to gone, with the lock held: N7 empties every queue, each {@code no_row_matches} taken
     * aside for row 14's no-AI path and every other event dropped; what is to be told waits for the main server thread.
     * The companion the AI drove is the one candidate now ({@link #drives}); with none or more than one, it drove none.
     * The log has the {@code gone} line, then a line for each event dropped, both made from the one {@link WentAway}.
     */
    private void goAway(WentAway.Why why, Instant now) {
        attached = false;
        List<TrackedCompanion> found = candidates();
        noteWhoIsDriven(found);
        Optional<String> driven = found.size() == 1 ? Optional.of(found.getFirst().key()) : Optional.empty();
        List<QueuedEvent> dropped = new ArrayList<>();
        List<String> droppedFor = new ArrayList<>();
        List<Kept> kept = new ArrayList<>();
        for (TrackedCompanion companion : companions.values()) {
            for (QueuedEvent event : companion.queue().clear()) {
                if (event.detail() instanceof EventDetail.Returned) {
                    // The AI app is still to be told of the return: the notice is due again, kept apart from the queue.
                    companion.setNoticeDue(true);
                }
                if (event.detail() instanceof EventDetail.NoRowMatches) {
                    kept.add(new Kept(companion, event.withNoAi()));
                } else {
                    dropped.add(event);
                    droppedFor.add(companion.key());
                }
            }
        }
        WentAway wentAway = new WentAway(why, driven, dropped);
        // Only silence leads to leaving; a deliberate stop keeps the last order (N10; owner's coordinator, issue 420),
        // and so does the end at the limit of calls (N16).
        toLeave = why == WentAway.Why.NO_CALL ? lastDriven : null;
        log(DecisionLines.gone(now, wentAway));
        for (int i = 0; i < wentAway.dropped().size(); i++) {
            log(DecisionLines.eventDropped(now, droppedFor.get(i), wentAway.dropped().get(i),
                    DecisionLines.Dropped.AI_GONE));
        }
        toCarryOut.add(new Going(wentAway, kept));
    }

    /**
     * On the main server thread: the owner's line of open point f2 (W2), once for this change, to the owner of the
     * companion the AI drove, if that owner is still online (a companion is known only while its owner is); then each
     * kept {@code no_row_matches} goes where row 14 sends it with no AI attached (N7), unless its companion has ended,
     * which ends what it asked about (section 6).
     */
    private void carryOut(Going going) {
        going.wentAway().companion().filter(key -> tracked(key) != null)
                .ifPresent(key -> game.tellOwner(key, OwnerLine.AI_GONE));
        for (Kept kept : going.kept()) {
            if (tracked(kept.companion().key()) == kept.companion()
                    && kept.withNoAi() instanceof Escalation.Asked.TheOwner owner) {
                askOwner(kept.companion().key(), owner);
            }
        }
    }

    /**
     * The AI app was heard from: a message reached the endpoint, any of them (an {@code initialize}, a {@code ping}, a
     * tool call, a call that fails or one that is refused as unknown), counted at its arrival. Called by the protocol
     * for every message it is given, on the listener's threads. It only moves the time {@link #askWhetherToLeave}
     * counts from, never back.
     */
    public void heardFrom() {
        lock.lock();
        try {
            heard();
        } finally {
            lock.unlock();
        }
    }

    /**
     * A message that is a call of the {@code stop} tool arrived (told by {@link McpProtocol}, which decides it once,
     * before the tool runs): contact for the count of leaving, but a deliberate stop is not the app talking again, so it
     * asks for no return. A request an earlier message made stays.
     */
    public void heardAStop() {
        lock.lock();
        try {
            lastContactNanos = clock.nanos();
        } finally {
            lock.unlock();
        }
    }

    /**
     * With the lock held. A contact asks for a return only if exactly one companion is put away at this moment (not
     * leaving: that one asks for nothing, the next contact does), and the request names that owner and the number of
     * that putting away as they are now. It names nobody else: the endpoint has no token (decision record 7), so with
     * several put away a contact brings back none. The request is carried out by {@link #askWhetherToReturn}. Only
     * the protocol's one notice of an arrival, {@link #heardFrom}, calls this: a tool that runs afterwards, such as a
     * wait call, moves the time on but asks for nothing, as the state may have changed since the arrival.
     */
    private void heard() {
        lastContactNanos = clock.nanos();
        List<TrackedCompanion> putAway = companions.values().stream().filter(TrackedCompanion::isPutAway).toList();
        if (putAway.size() == 1) {
            ReturnRequest request = new ReturnRequest(putAway.getFirst().key(), putAway.getFirst().putAwayNumber());
            if (!returnRequests.contains(request)) {
                returnRequests.add(request);
            }
        }
    }

    /** The owner and the number of the putting away a contact found, to be carried out on the main server thread. */
    private record ReturnRequest(String key, long number) {
    }

    /**
     * Asked once a second on the main server thread, after {@link #askWhetherToLeave}: carries out the requests the
     * contacts made, each by {@link LoopGame#bringBack}, with the lock let go. The game brings back only if that owner
     * and number are still the putting away that stands, and the owner is online and not waiting for a second login;
     * otherwise the request is dropped. Each request is used up here, whatever the game answers; a contact that comes
     * once the companion is put away again asks anew.
     */
    public void askWhetherToReturn() {
        List<ReturnRequest> due;
        lock.lock();
        try {
            due = List.copyOf(returnRequests);
            returnRequests.clear();
        } finally {
            lock.unlock();
        }
        due.forEach(request -> game.bringBack(request.key(), request.number()));
        List<String> noticesDue;
        lock.lock();
        try {
            noticesDue = companions.values().stream().filter(TrackedCompanion::noticeDue).map(TrackedCompanion::key)
                    .toList();
        } finally {
            lock.unlock();
        }
        noticesDue.forEach(this::queueTheNotice);
    }

    /**
     * The owner's ruling of 2026-12-25 for the AI app closed mid-play, and in no other case: "for up to 200sec then 2"
     * (keep the last order, then leave), counted "At the last contact" (2026-12-26). Asked once a second on the main
     * server thread, after {@link #askWhetherGone}. The companion the AI drove as it went gone leaves when both hold:
     * the AI is gone by the contract's own rule (section 4: {@code stop}, or no wait call open and none arrived for
     * {@code ai-loop.gone-after-seconds}), and {@code ai-loop.leave-after-seconds} (200) have passed since the app was
     * last heard from ({@link #heardFrom}), by the monotonic clock, at that limit and not before. Only silence leads
     * here: an AI that called {@code stop} keeps the last order (N10), as on main. Any contact since moves that time on; a wait
     * call attaches the AI again and ends the count. A companion no AI ever drove, or one the loop no longer knows as
     * the same, never leaves by this. While the companion is no candidate, as when their owner's second login has not
     * joined yet, the leave is put off, also when the AI went gone meanwhile: all of this is asked anew once they are
     * one again.
     *
     * <p>In one step under the lock the conditions are read, the count ends and the companion is marked as away, so a
     * wait call that arrives after it finds no candidate; it counts as contact and asks for nothing. Then the game puts
     * them away and tells their owner ({@link LoopGame#leave}), with the lock let go. They stay known to the loop, and
     * come back only by {@link #companionCameBack}. If the game has nobody to put away, they have ended.
     *
     * @return the key of the companion who left, if one did
     */
    public Optional<String> askWhetherToLeave() {
        TrackedCompanion leaving;
        lock.lock();
        try {
            if (toLeave == null || attached) {
                return Optional.empty();
            }
            if (companions.get(toLeave.key()) != toLeave) {
                toLeave = null;
                return Optional.empty();
            }
            if (clock.nanos() - lastContactNanos < leaveAfter.toNanos()
                    || !candidates().contains(toLeave)) {
                return Optional.empty();
            }
            leaving = toLeave;
            toLeave = null;
            leaving.setLeaving();
        } finally {
            lock.unlock();
        }
        if (!game.leave(leaving.key())) {
            companionEnded(leaving.key(), DecisionLines.Ended.LEFT);
        }
        return Optional.of(leaving.key());
    }

    /** One change to gone, waiting for the main server thread. */
    private record Going(WentAway wentAway, List<Kept> kept) {
    }

    /**
     * A {@code no_row_matches} that was queued for this companion when the AI went: who row 14 asks with no AI attached,
     * as kept with the queued event.
     */
    private record Kept(TrackedCompanion companion, Escalation.Asked withNoAi) {
    }

    /** {@code get_status}: the one candidate's snapshot now. Takes nothing off the queue. */
    public Map<String, Object> getStatus() {
        return endedByTheCallLimitUnless(() -> false).orElseGet(this::statusNow);
    }

    private Map<String, Object> statusNow() {
        String key;
        lock.lock();
        try {
            List<TrackedCompanion> found = candidates();
            if (found.isEmpty()) {
                return becauseNobodyCame(Answers.refused(Answers.NO_COMPANION));
            }
            if (found.size() > 1) {
                return Answers.refused(Answers.MORE_THAN_ONE_COMPANION);
            }
            key = found.getFirst().key();
        } finally {
            lock.unlock();
        }
        Optional<Optional<Map<String, Object>>> taken = handOff.run(
                () -> tracked(key) == null ? Optional.<Map<String, Object>>empty() : game.snapshot(key)
                        .map(snapshot -> Answers.because(Answers.snapshot(snapshot), game.errorOf(key))));
        if (taken.isEmpty()) {
            logWithTheLock(() -> DecisionLines.getStatusBusy(game.now(), key));
            return Answers.refused(Answers.SERVER_BUSY);
        }
        return taken.get().orElseGet(() -> becauseNobodyCame(Answers.refused(Answers.NO_COMPANION)));
    }

    /**
     * {@code give_order} (contract, sections 1, 3 and 6): the checks, the entry point and the version, all on the main
     * server thread, so no order the owner types can come in between. When the main thread does not take the work up
     * within the hand-off limit, nothing is applied and the answer is {@code server_busy}, which is not an order received
     * for the event: the same order may come again. Past the limit of calls only the order for the event in hand is
     * taken; no other is, nor logged as received (N16).
     */
    public Map<String, Object> giveOrder(Map<String, Object> inputs) {
        GiveOrderCall call = GiveOrderCall.read(inputs);
        return endedByTheCallLimitUnless(() -> isForTheEventInHand(call)).orElseGet(() -> orderGiven(call));
    }

    private Map<String, Object> orderGiven(GiveOrderCall call) {
        Optional<Map<String, Object>> answered = handOff.runUnlessLate(() -> orderOnTheMainThread(call));
        if (answered.isEmpty()) {
            logWithTheLock(() -> DecisionLines.giveOrderBusy(game.now(), theOneCandidate(), call));
            return Answers.refused(Answers.SERVER_BUSY);
        }
        return answered.get();
    }

    /**
     * {@code /companion ask}, typed by this companion's owner: criterion 14's checks in their order, the first that
     * applies being all that happens. Raised only for the one companion the calls act on, with an AI attached, with a
     * snapshot and the version taken now. If no event can be made after all (the companion ended in that instant, or no
     * snapshot could be taken), the answer is {@link AskRule.Answer#NOT_RAISED} and nothing is kept, never a silent
     * {@code RAISED}. Call on the main server thread, from the command.
     */
    public AskRule.Answer request(String key, String typedWords, Presence presence) {
        Optional<String> words = AskRule.words(typedWords);
        AskRule.Answer answer;
        lock.lock();
        try {
            // The two parts of drives(key), kept apart because the request's answer tells the owner which one failed.
            answer = AskRule.answer(words, presence, isTheOneCandidate(key), attached);
        } finally {
            lock.unlock();
        }
        if (answer != AskRule.Answer.RAISED) {
            return answer;
        }
        return raiseIfDriven(key, new EventDetail.Request(PersonText.byOwner(words.orElseThrow())))
                .map(queued -> AskRule.Answer.RAISED)
                .orElse(AskRule.Answer.NOT_RAISED);
    }

    /**
     * Contract, section 4: attached from the first {@code wait_for_event} call the endpoint receives, and again from
     * the first that arrives after "gone". It belongs to no companion, so a fresh companion or its owner joining again
     * keeps it. "Gone" ends it: {@link #stop}, the clock ({@link #askWhetherGone}), or the limit of calls (N16).
     */
    public boolean isAttached() {
        lock.lock();
        try {
            return attached;
        } finally {
            lock.unlock();
        }
    }

    /**
     * E-06 row 13's question, asked once a second on the main server thread: the companion the calls act on, if the
     * interval of open point e has run out with an AI attached; empty otherwise, and with no single candidate (the Epic 0
     * design, S0.2.3). Whether a timer is then made is the table's and the routing's to say; making one starts the
     * interval again ({@link #raise}).
     *
     * @param now the time to judge by, the game's ({@link LoopGame#now})
     */
    public Optional<String> nudgeDue(Instant now) {
        lock.lock();
        try {
            if (!attached || now.isBefore(nudgeFrom.plus(nudgeInterval))) {
                return Optional.empty();
            }
            List<TrackedCompanion> found = candidates();
            return found.size() == 1 ? Optional.of(found.getFirst().key()) : Optional.empty();
        } finally {
            lock.unlock();
        }
    }

    /**
     * Whether an AI drives this companion: an AI is attached (contract, section 4) and this companion is the one the
     * calls act on, the one candidate (section 1; N2). Spike E-06's escalation target asks the AI "when an AI session
     * drives the bot"; the Epic 0 design's decision 28, extended to rows 6, 13 and 14 by the Epic 0 design's S0.2.3
     * (Proposed), treats a companion the calls do not act on as having no AI. The request and the route of what the
     * table escalates both ask this.
     */
    public boolean drives(String key) {
        lock.lock();
        try {
            return attached && isTheOneCandidate(key);
        } finally {
            lock.unlock();
        }
    }

    private boolean isTheOneCandidate(String key) {
        return candidates().stream().map(TrackedCompanion::key).toList().equals(List.of(key));
    }

    /** True while a {@code wait_for_event} call is open. Section 4's "gone" by the clock never comes while one is. */
    public boolean hasOpenWait() {
        lock.lock();
        try {
            return openWaits > 0;
        } finally {
            lock.unlock();
        }
    }

    // ---- the order, on the main server thread ----

    /**
     * Contract, section 3: the checks every order meets, in their order, the first that fails being the outcome with
     * nothing applied; then the typed command's entry point, which makes the last two checks and applies the word. An order
     * taken on raises the version and does to queued events what section 6 says; one that comes to nothing, such as
     * {@code nothing_waiting}, does neither ({@link Outcome#raisesTheVersion}). A {@code NO_CHANGE} that passes, for a
     * request, tells the owner the line of open point n (criterion 13).
     *
     * <p>Criterion 9 (G-08) is held here as a guard, before anything is read or marked: off the main server thread the
     * order is not applied and the call fails with an exception that names the rule. An exception, not a refusal code,
     * because it is a fault of the hand-off, not an answer the contract gives the AI: the listener logs the failed call,
     * and the AI gets an error, never an outcome that looks like a decision. The event is not used up. The guard covers
     * the AI's path only: an order the owner types reaches the entry point from the game's own command, which the
     * platform always runs on the main server thread, so it never comes through here.
     */
    private Map<String, Object> orderOnTheMainThread(GiveOrderCall call) {
        if (!game.isMainServerThread()) {
            throw new IllegalStateException("an order may be applied only on the main server thread (S0.2.2, criterion 9;"
                    + " G-08), and this is " + Thread.currentThread().getName());
        }
        TrackedCompanion companion;
        TrackedCompanion.Delivered event;
        lock.lock();
        try {
            List<TrackedCompanion> found = candidates();
            if (found.size() != 1) {
                Outcome refused =
                        found.isEmpty() ? Outcome.REFUSED_NO_COMPANION : Outcome.REFUSED_MORE_THAN_ONE_COMPANION;
                log(DecisionLines.orderReceived(game.now(), null, call, refused, List.of(), null));
                Map<String, Object> answer = Answers.orderRefused(refused);
                return found.isEmpty() ? becauseNobodyCame(answer) : answer;
            }
            companion = found.getFirst();
            Optional<TrackedCompanion.Delivered> delivered = companion.delivered(call.eventId());
            Optional<Outcome> refusal = refusalBeforeTheEntryPoint(companion, delivered, call.word());
            delivered.ifPresent(TrackedCompanion.Delivered::markAnswered);
            if (refusal.isPresent()) {
                log(DecisionLines.orderReceived(game.now(), companion.key(), call, refusal.get(), List.of(),
                        companion.version()));
                return Answers.order(refusal.get(), List.of(), List.of(), companion.version());
            }
            event = delivered.orElseThrow();
        } finally {
            lock.unlock();
        }
        OrderWord word = call.word().orElseThrow();
        OrderResult result = applied(companion.key(), word, call.arguments());
        List<String> said = new ArrayList<>(result.saidToOwner());
        if (result.outcome() == Outcome.NO_CHANGE && event.kind() == EventKind.REQUEST) {
            said.add(game.tellOwner(companion.key(), OwnerLine.HEARD_YOU));
        }
        long version;
        lock.lock();
        try {
            List<QueuedEvent> dropped =
                    result.outcome().raisesTheVersion() ? raiseVersion(companion.key(), true) : List.of();
            version = companion.version();
            Instant now = game.now();
            log(DecisionLines.orderReceived(now, companion.key(), call, result.outcome(), result.effects(),
                    version));
            logDrops(now, companion.key(), dropped, DecisionLines.Dropped.AI_ORDER);
        } finally {
            lock.unlock();
        }
        return Answers.because(Answers.order(result.outcome(), result.effects(), said, version),
                result.outcome().isRefusal() ? game.errorOf(companion.key()) : Optional.empty());
    }

    /** The game carries the AI's order out; what its tables answer meanwhile is about that order ({@link #triaged}). */
    private OrderResult applied(String key, OrderWord word, Map<String, Object> arguments) {
        carriesOutAnAiOrder = true;
        try {
            return game.applyOrder(key, word, arguments);
        } finally {
            carriesOutAnAiOrder = false;
        }
    }

    /**
     * The third to sixth of section 3's checks, which the loop makes: an event not delivered to this companion, a second
     * order for it (open point d), an event older than the companion's version (E-05), a word outside the list (open
     * point c). Empty if the order passes them all.
     */
    private static Optional<Outcome> refusalBeforeTheEntryPoint(TrackedCompanion companion,
                                                                Optional<TrackedCompanion.Delivered> delivered,
                                                                Optional<OrderWord> word) {
        if (delivered.isEmpty()) {
            return Optional.of(Outcome.REFUSED_UNKNOWN_EVENT);
        }
        if (delivered.get().answered()) {
            return Optional.of(Outcome.REFUSED_SECOND_ORDER);
        }
        if (delivered.get().version() < companion.version()) {
            return Optional.of(Outcome.REFUSED_STALE);
        }
        return word.isEmpty() ? Optional.of(Outcome.REFUSED_UNKNOWN_WORD) : Optional.empty();
    }

    // ---- the wait, with the lock held ----

    private Map<String, Object> waitAs(long ticket) {
        long deadline = clock.nanos() + waitLimit.toNanos();
        String waitingFor = null;
        while (true) {
            if (ticket != latestWait) {
                return replaced();
            }
            if (waitingFor != null && !exists(waitingFor)) {
                return Answers.sessionEnded();
            }
            List<TrackedCompanion> found = candidates();
            if (found.size() == 1) {
                TrackedCompanion companion = found.getFirst();
                waitingFor = companion.id();
                Optional<QueuedEvent> head = companion.queue().head();
                if (head.isPresent()) {
                    Optional<Map<String, Object>> answer = deliver(companion, head.get(), ticket, deadline);
                    if (answer.isPresent()) {
                        return answer.get();
                    }
                    continue;
                }
            }
            long left = deadline - clock.nanos();
            if (left <= 0L) {
                return timerRanOut();
            }
            try {
                changed.awaitNanos(clock.waitSlice(left));
            } catch (InterruptedException stopping) {
                // The listener is stopping with the server: whatever is answered here is not sent.
                Thread.currentThread().interrupt();
                return timerRanOut();
            }
        }
    }

    /**
     * Delivered once, taken off the queue as it goes. Only an event a version rise marked for refresh goes through the
     * hand-off; every other is delivered with the snapshot it was made with. Empty if the queue must be looked at again:
     * it changed meanwhile, or the main server thread has not answered and the wait timer still runs.
     */
    private Optional<Map<String, Object>> deliver(TrackedCompanion companion, QueuedEvent head, long ticket, long deadline) {
        if (!head.needsRefresh()) {
            return Optional.of(handedOut(companion, head, head));
        }
        if (deadline - clock.nanos() <= 0L) {
            // No new hand-off once the wait timer has run out, whatever made the last one stale, so a wait call takes at
            // most its timer and one hand-off. The answer is the busy path's at its timer (contract, section 6); the event
            // stays first in the queue.
            return Optional.of(busyWith(companion, head));
        }
        long triedAt = clock.nanos();
        Optional<Optional<QueuedEvent>> answered = refreshedOnTheMainThread(companion, head);
        if (ticket != latestWait) {
            return Optional.of(replaced());
        }
        if (!exists(companion.id())) {
            return Optional.empty();
        }
        if (answered.isEmpty()) {
            return whenTheMainThreadIsBusyAtDelivery(deadline, triedAt)
                    .filter(busy -> companion.queue().head().orElse(null) == head)
                    .map(busy -> busyWith(companion, head));
        }
        Optional<QueuedEvent> fresh = answered.get();
        if (fresh.isEmpty() || companion.queue().head().orElse(null) != head
                || fresh.get().version() != companion.version()) {
            return Optional.empty();
        }
        return Optional.of(handedOut(companion, head, fresh.get()));
    }

    /**
     * Taken off the queue, and noted as delivered as it goes out, so the AI can answer it with one order. Every delivery
     * passes here, so here row 13's interval starts again (contract, section 8).
     */
    private Map<String, Object> handedOut(TrackedCompanion companion, QueuedEvent queued, QueuedEvent asDelivered) {
        companion.queue().remove(queued);
        companion.noteDelivered(asDelivered);
        lastDriven = companion;
        Instant now = game.now();
        nudgeFrom = now;
        log(DecisionLines.eventSent(now, companion.key(), asDelivered, asDelivered != queued));
        return Answers.event(asDelivered);
    }

    /** An older wait call gives way to a newer one (contract, section 6), with its {@code wait_replaced} line. */
    private Map<String, Object> replaced() {
        log(DecisionLines.waitReplaced(game.now(), theOneCandidate()));
        return Answers.replaced();
    }

    /**
     * The busy answer at a wait call's timer, with its {@code server_busy} line naming the event first in the queue.
     */
    private Map<String, Object> busyWith(TrackedCompanion companion, QueuedEvent head) {
        log(DecisionLines.waitBusy(game.now(), companion.key(), head.id()));
        return Answers.refused(Answers.SERVER_BUSY);
    }

    /**
     * The event with the companion's current version and a snapshot taken now, both read on the main server thread in
     * one go. The lock is let go meanwhile, so the main thread is never kept waiting on a wait call, and may end the
     * companion meanwhile: then no snapshot is asked for, and the inner answer is empty. The outer answer is
     * empty when the main thread did not answer.
     */
    private Optional<Optional<QueuedEvent>> refreshedOnTheMainThread(TrackedCompanion companion, QueuedEvent head) {
        lock.unlock();
        try {
            return handOff.run(() -> tracked(companion.key()) != companion
                    ? Optional.<QueuedEvent>empty()
                    : game.snapshot(companion.key()).map(snapshot -> head.refreshed(versionOf(companion), snapshot)));
        } finally {
            lock.lock();
        }
    }

    /**
     * An event marked for a fresh snapshot, and the main server thread did not answer one try within 2 seconds. The event
     * stays first in the queue and keeps its {@code made_at}. While the wait timer runs, it is tried again; only once the
     * timer has run out with no snapshot does the call answer {@code server_busy}, as {@code more_than_one_companion} is
     * held to the timer, so a busy server never makes a fast loop. The next wait call tries again. So a wait call can
     * take its timer plus one try (47 seconds at the defaults). Loop contract, section 6 (Proposed); kept in this one method.
     *
     * <p>Tries are at most one a hand-off limit apart, so a main thread that refuses work at once (the plugin disabled)
     * is not asked in a fast loop; a change to the queue meanwhile (a signal on the condition) wakes the call early,
     * and nothing else does: the end of a wait slice only has the call look at the clock again. An interrupted call
     * (the listener stopping) stops trying and answers as when the timer runs out.
     */
    private Optional<Map<String, Object>> whenTheMainThreadIsBusyAtDelivery(long deadline, long triedAt) {
        if (deadline - clock.nanos() <= 0L || Thread.currentThread().isInterrupted()) {
            return Optional.of(Answers.refused(Answers.SERVER_BUSY));
        }
        long seen = signals;
        while (true) {
            long untilTheNextTry =
                    Math.min(handOffLimit.toNanos() - (clock.nanos() - triedAt), deadline - clock.nanos());
            if (untilTheNextTry <= 0L) {
                return Optional.empty();
            }
            try {
                changed.awaitNanos(clock.waitSlice(untilTheNextTry));
            } catch (InterruptedException stopping) {
                Thread.currentThread().interrupt();
                return Optional.of(Answers.refused(Answers.SERVER_BUSY));
            }
            if (signals != seen) {
                // A real signal: the queue changed, or a newer wait call arrived. Look again now.
                return Optional.empty();
            }
            // The end of one slice, or a spurious wake, is no leave to try again: only the time that is left says.
        }
    }

    /** Contract, section 1: refused with more than one candidate, but only when the timer runs out, so no fast loop. */
    private Map<String, Object> timerRanOut() {
        List<TrackedCompanion> found = candidates();
        return switch (found.size()) {
            case 0 -> becauseNobodyCame(Answers.nothingYet(Answers.NONE));
            case 1 -> Answers.nothingYet(Answers.HERE);
            default -> Answers.refused(Answers.MORE_THAN_ONE_COMPANION);
        };
    }

    /** With the lock held: something a waiting call looks at has changed. */
    private void signalChange() {
        signals++;
        changed.signalAll();
    }

    /** With the lock held: the game's candidates the loop knows, but for one who has left by themselves. */
    private List<TrackedCompanion> candidates() {
        return game.candidates().stream().map(companions::get).filter(Objects::nonNull)
                .filter(companion -> !companion.isAway()).toList();
    }

    private boolean exists(String id) {
        return companions.values().stream().anyMatch(companion -> companion.id().equals(id));
    }

    private TrackedCompanion tracked(String key) {
        lock.lock();
        try {
            return companions.get(key);
        } finally {
            lock.unlock();
        }
    }

    private long versionOf(TrackedCompanion companion) {
        lock.lock();
        try {
            return companion.version();
        } finally {
            lock.unlock();
        }
    }

    /** What waits on this companion's queue now, oldest first; empty for a companion the loop does not know. */
    public List<QueuedEvent> queued(String key) {
        lock.lock();
        try {
            TrackedCompanion companion = companions.get(key);
            return companion == null ? List.of() : companion.queue().events();
        } finally {
            lock.unlock();
        }
    }

    // ---- the decision log's lines for what the game and the app tell the loop ----

    /**
     * The app sent {@code initialize} (contract, section 5, {@code client_connected}): its name and version as it sent
     * them in {@code clientInfo}, kept for the next {@code attached} line. Called on the listener's thread.
     *
     * @param clientInfo the {@code initialize} call's {@code clientInfo}, as parsed; anything but a mapping counts as
     *     none
     */
    public void clientConnected(Object clientInfo) {
        Map<String, Object> client = new LinkedHashMap<>();
        Map<?, ?> sent = clientInfo instanceof Map<?, ?> info ? info : Map.of();
        client.put("name", sent.get("name") instanceof String name ? TextCut.person(name, TextCut.NAME) : null);
        client.put("version",
                sent.get("version") instanceof String version ? TextCut.person(version, TextCut.NAME) : null);
        lock.lock();
        try {
            lastClient = client;
            log(DecisionLines.clientConnected(game.now(), theOneCandidate(), client));
        } finally {
            lock.unlock();
        }
    }

    /**
     * What this companion's events table answered, each time it is asked; a {@code table_row} line is written only for
     * the rows that write one ({@link TableRow#of}), so a row asked on every tick writes none. Call on the main server
     * thread.
     */
    public void tableAnswered(String key, CompanionEvents.Decision answer) {
        TableRow.of(answer).ifPresent(row -> tableRow(key, row));
    }

    /**
     * Row 1: what the triage table answered for a new order to this companion, typed or the AI's. Main server thread.
     * Of a typed follow or hold there is no line while its owner's orders are only counted ({@link TypedOrderPace}).
     */
    public void triaged(String key, Triage.Decision answer) {
        lock.lock();
        try {
            TrackedCompanion companion = companions.get(key);
            boolean onlyCounted = companion != null && !carriesOutAnAiOrder
                    && companion.typedOrders().isUsedUp(game.now());
            if (!onlyCounted || !TableRow.isObeyed(answer)) {
                tableRow(key, TableRow.triaged(answer));
            }
        } finally {
            lock.unlock();
        }
    }

    /**
     * Row 1, as {@link #triaged}, of an order the triage table takes on and the backlog has no room for. Of the
     * owner's, clicked or typed, many in a minute are counted in one line ({@link TypedOrderPace}). Main server thread.
     */
    public void triagedAndRefused(String key, Triage.Decision answer) {
        lock.lock();
        try {
            TrackedCompanion companion = companions.get(key);
            if (companion == null || carriesOutAnAiOrder) {
                triaged(key, answer);
                return;
            }
            companion.refusedOrders().lineForRefused(game.now(), key, TableRow.triaged(answer)).ifPresent(this::log);
        } finally {
            lock.unlock();
        }
    }

    /**
     * Row 14 with no AI driving this companion, for an order word the tables cannot weigh: the owner is asked in chat,
     * as today's ask-the-owner does, with one {@code table_row} line (S0.2.5, criterion 9). Every asking of the owner
     * for row 14 passes here. Call on the main server thread.
     */
    public void askOwner(String key, Escalation.Asked.TheOwner asked) {
        tableRow(key, TableRow.ASK_OWNER);
        game.askOwner(key, asked);
    }

    /**
     * One line for what happened to this companion, if the loop knows it. An error's is written for one it does not
     * know too, as the error may be why none came.
     */
    public void happened(String key, LifeEvent event) {
        lock.lock();
        try {
            if (companions.containsKey(key) || event.kind() == LogLine.Kind.ERROR) {
                log(DecisionLines.lifeEvent(game.now(), key, event));
            }
        } finally {
            lock.unlock();
        }
    }

    /** One {@code table_row} line, for a companion the loop knows. */
    private void tableRow(String key, TableRow row) {
        lock.lock();
        try {
            if (companions.containsKey(key)) {
                log(DecisionLines.tableRow(game.now(), key, row));
            }
        } finally {
            lock.unlock();
        }
    }

    /** With the lock held: every line goes this way, after the typed orders that were held back. */
    private void log(LogLine line) {
        writeHeldBack();
        game.log(line);
    }

    /** With the lock held: every companion's orders held back, oldest first, so that no time goes back. */
    private void writeHeldBack() {
        companions.values().stream()
                .flatMap(companion -> Stream.of(companion.typedOrders(), companion.refusedOrders()))
                .flatMap(pace -> pace.takeHeldBack().stream())
                .sorted(Comparator.comparing(LogLine::t)).forEach(game::log);
    }

    /** With the lock held: a line for each event dropped, in the order dropped. */
    private void logDrops(Instant now, String key, List<QueuedEvent> dropped, DecisionLines.Dropped why) {
        dropped.forEach(event -> log(DecisionLines.eventDropped(now, key, event, why)));
    }

    /** The line made and handed on with the lock held, so it takes its place among the others. */
    private void logWithTheLock(Supplier<LogLine> line) {
        lock.lock();
        try {
            log(line.get());
        } finally {
            lock.unlock();
        }
    }

    /** With the lock held: the key of the one candidate, or null with none or more than one. */
    private String theOneCandidate() {
        List<TrackedCompanion> found = candidates();
        return found.size() == 1 ? found.getFirst().key() : null;
    }

    // ---- for the unit tests ----

    /**
     * For the unit tests and the headless checks only, which put events on the queue directly: as an order from the AI
     * that raised the version does to the queue, without an order. Returns the events it dropped, each with its line.
     */
    public List<QueuedEvent> aiOrderRaisedVersion(String key) {
        lock.lock();
        try {
            List<QueuedEvent> dropped = raiseVersion(key, true);
            logDrops(game.now(), key, dropped, DecisionLines.Dropped.AI_ORDER);
            return dropped;
        } finally {
            lock.unlock();
        }
    }

    long version(String key) {
        lock.lock();
        try {
            return companions.get(key).version();
        } finally {
            lock.unlock();
        }
    }
}
