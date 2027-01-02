package dev.hallonia.spike.core;

import java.time.Duration;
import java.time.Instant;
import java.time.InstantSource;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalLong;
import java.util.Set;
import java.util.UUID;

/**
 * The companions of the players on the server, one for each owner, by the owner's id, in memory: a restart forgets
 * them. It takes no game class and names no platform: the companions themselves ({@link MemberMaker}), its words, the
 * join rule with its settings and clock, how long a second login's wait lasts and by which clock, who is told of a
 * companion made or ended, and where its log lines go are given, so a check or a test can give its own.
 *
 * <p>Where a companion stood when their owner left is kept, by the owner's id, in memory: a leave reads the companion's
 * last place, takes the companion out, then keeps that place with the time by the join rule ({@link JoinRule#keep}),
 * or, if they stood nowhere this visit (dead, or never appeared), forgets what was kept for that owner. A join asks the
 * join rule with what is kept and gives the arrival the rule's places to try and the kept standing. A join does not
 * remove what is kept; the next leave replaces or forgets it. No other take-out, a trouble's, keeps or forgets
 * anything. A leave that throws, while the last place is read or while the body is taken out, keeps nothing from this
 * visit and forgets what was kept before (issue 454), so that no older place is ever used. The stop forgets every kept
 * place: kept for as long as the server runs, no longer.
 *
 * <p>A join that finds the owner's companion still in the session keeps them (the owner's decision, 2026-12-17:
 * "Re-bind the existing one"): the same companion, body and all, answers the new login from then on. That is a join no
 * leave came before; after a leave there is no companion to find. The maker is asked first
 * ({@link MemberMaker#goesOn}): a throw there ends the companion, as a join that threw.
 *
 * <p>A second way out, a leave caused by a second login of the same account ({@link #leftForSecondLogin}), keeps the
 * companion where it stands for up to the limit the session is given, by the clock it is given: the companion is
 * paused once as the wait begins ({@link SessionMember#pause}), so that what its body is doing, which no tick ends now,
 * stops; it is not ticked or asked anything meanwhile, the listener is told that it waits
 * ({@link SessionListener#waits}) and not that it ended, and nothing is kept or forgotten. A join for that owner in
 * time is the join above, and the next tick carries on as after any pause. At or over the limit,
 * at a tick, the companion has an ordinary leave. A limit of zero turns this off: that way out is then an ordinary
 * leave. The stop takes a waiting companion out as any other.
 *
 * <p>A third way out ends nothing: a companion that leaves by itself ({@link #putAway}) stays in the session with all
 * it carries, first leaving, until its body is confirmed out of the world, then put away. In both it is not ticked, and
 * its owner can bring it back once it is put away ({@link #comeBack}). A log-out, a companion made fresh and the stop
 * end one that is leaving or put away as any other.
 *
 * <p>No {@link RuntimeException} a companion throws reaches the game, but for one thrown as a companion is made fresh,
 * which goes to the caller ({@link #fresh}). The tick runs each companion through the core's {@link TickGuard}, over a
 * copy of the owners' ids: a companion whose tick throws is kept, body and all, and ticked again; the
 * trouble is logged when it starts and their owner told once, not again while it lasts, and once more after a clean
 * tick and a new trouble. A companion that asks to be replaced ({@link SessionMember#asksToBeReplaced}), right after
 * its tick, is replaced by a new one that takes its place and its seat, if the maker can make one. A join and a
 * leave each run inside one containment of their own: the trouble is
 * logged and that companion is taken out ({@link #takeOut}): they leave the session, then their body is taken out of
 * the world, inside a try of its own; the owner whose join threw is told so, a leave's owner nothing. Every telling is
 * contained: an owner or a listener who throws as they are told is logged. The server and the other owners carry on. An
 * {@link Error} still passes. The log is trusted not to throw: a throw from it is not contained. A take-out
 * that throws can leave a body in the world that no session refers to, until its area unloads or the server stops.
 *
 * @param <O> the platform's own owner
 * @param <M> the companion, as the platform makes it
 */
public final class CompanionSession<O extends Owner, M extends SessionMember> {
    /** An owner's companion, and the seat its owner's present login sits in. */
    private record Seated<O extends Owner, M>(M member, OwnerSeat<O> seat) {
    }

    /**
     * A companion that leaves by itself, or has: the number of that putting away, no other of this session has it; what
     * its owner is told; and whether its body is confirmed out of the world.
     */
    private record Away(long number, PutAwayLines lines, boolean confirmed) {
        Away once() {
            return new Away(number, lines, true);
        }
    }

    /** Logged as a companion begins to leave by itself. */
    public static final String LEAVES_LINE = "leaving by itself: put away once its body is out of the world";
    /** Logged once if the first try did not get its body out of the world; what threw follows. */
    public static final String NOT_AWAY_YET_LINE = "putting it away did not work; it is tried again each tick";
    /** Logged once it is put away. */
    public static final String PUT_AWAY_LINE = "put away with what it carries";
    /** Logged as it is brought back. */
    public static final String COMES_BACK_LINE = "brought back: it appears beside its owner";
    /**
     * Logged when a replacement was due and did not work; what threw follows, if something did. The companion stays as
     * it was, and is not replaced later in the same trouble: a clean minute or a death must end that first.
     */
    public static final String NOT_REPLACED_LINE = "its tick kept throwing: a new companion in its place did not work";
    /** Logged when a new companion took the place of one that could not recover. */
    public static final String REPLACED_LINE = "its tick kept throwing: a new companion has taken its place";

    private final SessionWords words;
    private final MemberMaker<O, M> maker;
    private final JoinRule joinRule;
    private final SessionListener<O, M> listener;
    private final SessionLog log;
    private final Map<UUID, Seated<O, M>> companions = new HashMap<>();
    /** The owners whose companion the listener was told of, and not yet told the end of. */
    private final Set<UUID> toldOf = new HashSet<>();
    /** Where each owner's companion stood when the owner last left, with the time, as the join rule keeps it. */
    private final Map<UUID, JoinRule.Kept> kept = new HashMap<>();
    private final Duration secondLoginWait;
    private final InstantSource clock;
    /** The owners whose companion waits for a second login's owner to come back, with when each wait began. */
    private final Map<UUID, Instant> waiting = new HashMap<>();
    /** The owners whose companion is leaving by itself, or put away. */
    private final Map<UUID, Away> away = new HashMap<>();
    /** How many puttings away this session has begun; the last one's number. */
    private long puttingsAway;
    private final TickGuard<UUID> guard = new TickGuard<>(this::troubleInItsTick);
    /**
     * Companions out of the session whose removal threw, by owner, so that their body, which may still stand, is not
     * forgotten with them (issue 447): tried again every {@link Resurrection#TRY_EVERY_TICKS} ticks, at the server's
     * stop, and before a new companion is made for that owner. Memory only: a body is never saved.
     */
    private final Map<UUID, List<Debt<M>>> notRemoved = new HashMap<>();
    /** Ticks until the next round of retries; starts at 0 with each new debt. */
    private int ticksToDrain;
    /** The login of an owner who is waiting for a body to go, the latest one: joined from the retry once it has. */
    private final Map<UUID, O> pendingLogin = new HashMap<>();
    /** The owners on the server whose companion did not come, as the listener was told. */
    private final Set<UUID> withNobody = new HashSet<>();
    /** A body that still stands after this many rounds, a minute, is logged once more. */
    private static final int STILL_THERE_AFTER_ROUNDS = 60;

    /** A body whose removal threw: the exact member, so another body of the same owner is never taken for it. */
    private static final class Debt<M> {
        private final M member;
        private int rounds;

        Debt(M member) {
            this.member = member;
        }
    }

    public CompanionSession(SessionWords words, MemberMaker<O, M> maker, JoinRule joinRule,
                            SessionListener<O, M> listener, SessionLog log, Duration secondLoginWait,
                            InstantSource clock) {
        if (secondLoginWait.isNegative()) {
            throw new IllegalArgumentException("secondLoginWait is negative: " + secondLoginWait);
        }
        this.secondLoginWait = secondLoginWait;
        this.clock = clock;
        this.words = words;
        this.maker = maker;
        this.joinRule = joinRule;
        this.listener = listener;
        this.log = log;
    }

    /**
     * An owner has joined: the join rule is asked with what is kept for them, its answer is logged, the companion is
     * put in the session and made to arrive at the rule's places, the kept standing among them, then the listener is
     * told of them and the owner the welcome line. In that order, so that a throw during the arrival leaves the
     * companion where the containment takes it out; the owner whose join threw is then told so, in the maker's own
     * words if it made nobody on purpose ({@link StaysAway}). For an owner whose companion is still here, none of
     * that: see {@link #goesOn}.
     */
    public void joined(UUID id, O owner) {
        Seated<O, M> stillHere = companions.get(id);
        if (stillHere == null && !drained(id, false)) {
            boolean toldAlready = pendingLogin.containsKey(id);
            pendingLogin.put(id, owner);
            if (!toldAlready) {
                didNotCome(id, owner, KnownError.EARLIER_BODY, KnownError.EARLIER_BODY.line());
            }
            return;
        }
        pendingLogin.remove(id);
        if (stillHere != null) {
            goesOn(id, stillHere, owner);
        } else {
            containJoin(id, () -> join(id, owner)).ifPresent(trouble -> joinThrew(id, owner, trouble));
        }
    }

    /**
     * True while this owner's login waits for a body of an earlier companion of theirs to be out of the world
     * ({@link #joined}): it is joined by a later tick, or ends with a leave.
     */
    public boolean loginWaits(UUID id) {
        return pendingLogin.containsKey(id);
    }

    /** Its stack trace is in the log by now ({@link #contain}). A maker that made nobody on purpose has its own words. */
    private void joinThrew(UUID id, O owner, RuntimeException trouble) {
        if (trouble instanceof StaysAway away) {
            tell(owner, away.ownerLine());
        } else {
            didNotCome(id, owner, KnownError.UNKNOWN, KnownError.unknownLine("joining", trouble));
        }
    }

    /**
     * {@link #contain} for a join. An {@link Error}, such as a method this server's version does not have, has its line
     * too before it goes on: whoever called logs its stack trace.
     */
    private Optional<RuntimeException> containJoin(UUID id, Runnable join) {
        try {
            return contain(id, "joining", join);
        } catch (Error trouble) {
            new TickParts().run(() -> log.line(KnownError.unknownLine("joining", trouble)));
            throw trouble;
        }
    }

    /** The operator, the listener and the owner are each told why nobody came. */
    private void didNotCome(UUID id, O owner, KnownError why, String logLine) {
        log.line(logLine);
        withNobody.add(id);
        tellListener(() -> listener.didNotCome(id, owner, why));
        why.ownerLine(words.name()).ifPresent(line -> tell(owner, line));
    }

    /**
     * The maker is asked first, contained as a join is ({@link MemberMaker#goesOn}): a throw there takes the companion
     * out, no place is kept, and the new login is told as after a join that threw. Otherwise the companion is kept
     * ({@link #keep}); from then on nothing here takes it out, whatever throws, and each step is tried whatever the one
     * before it threw, so that no log keeps a line from the owner, or the maker's last step from being done.
     */
    private void goesOn(UUID id, Seated<O, M> companion, O newLogin) {
        List<MemberMaker.GoneOn> came = new ArrayList<>(1);
        Optional<RuntimeException> trouble =
                containJoin(id, () -> came.add(maker.goesOn(newLogin, companion.member())));
        if (trouble.isPresent()) {
            joinThrew(id, newLogin, trouble.get());
            return;
        }
        MemberMaker.GoneOn secondLogin = came.getFirst();
        EachTried.all(List.of(
                () -> keep(id, companion, newLogin),
                () -> say(JoinLines.STILL_HERE),
                () -> tell(newLogin, words.welcome().apply(words.name())),
                () -> secondLogin.ownerLine().ifPresent(line -> say(JoinLines.PUT_BACK)),
                () -> secondLogin.ownerLine().ifPresent(line -> tell(newLogin, line)),
                () -> lastStepOf(secondLogin)));
    }

    private void lastStepOf(MemberMaker.GoneOn secondLogin) {
        try {
            secondLogin.afterwards().run();
        } catch (RuntimeException threw) {
            report("the last step of a second login threw; the companion goes on", threw);
        }
    }

    /**
     * The companion answers the new login. Nothing else changes: no join rule asked, no body made or moved, what is
     * kept and the guard's memory of a trouble as they were. Nothing here takes the companion out. One that waited for
     * a second login's owner waits no longer. One leaving or put away stays that, and the listener, which was not told
     * that it waits, is not told it is back.
     */
    private void keep(UUID id, Seated<O, M> companion, O newLogin) {
        // First, so that no throw of a listener or a log leaves the old login in the seat.
        companion.seat().take(newLogin);
        boolean waited = waiting.remove(id) != null;
        if (waited && toldOf.contains(id) && !away.containsKey(id)) {
            tellListener(() -> listener.isBack(id));
        }
        Away putAwayNow = away.get(id);
        if (waited && putAwayNow != null && putAwayNow.confirmed()) {
            // The wait ends for one put away with a number of its own, so that nothing asked for during the wait, or
            // before it, brings it back: a contact of the app after the rejoin asks anew.
            puttingsAway++;
            Away renumbered = new Away(puttingsAway, putAwayNow.lines(), true);
            away.put(id, renumbered);
            if (toldOf.contains(id)) {
                tellListener(() -> listener.isPutAway(id, renumbered.number()));
            }
        }
    }

    private void join(UUID id, O owner) {
        Optional<JoinRule.Kept> keptForThem = Optional.ofNullable(kept.get(id));
        JoinRule.Aim aim = joinRule.aimOnJoining(keptForThem, owner.position());
        say(JoinLines.joining(aim));
        Seated<O, M> companion = seat(id, owner);
        companion.member().arrive(aim.tries(), keptForThem.map(JoinRule.Kept::stood));
        tellMade(id, companion, SessionListener.Made.JOINED);
        owner.tell(words.welcome().apply(words.name()));
    }

    /** A new companion for this owner, in the session and not arrived yet. */
    private Seated<O, M> seat(UUID id, O owner) {
        OwnerSeat<O> seat = new OwnerSeat<>(owner);
        Seated<O, M> companion = new Seated<>(maker.make(seat), seat);
        companions.put(id, companion);
        gate(id, companion.member());
        return companion;
    }

    /**
     * The owner's companion, if any, is replaced by a new one, made beside the owner. The new one is made first, while
     * the old one is still here ({@link MemberMaker#makeFresh}): a throw there changes nothing. Then the old one is
     * removed: a throw there goes to the caller, leaves the old one in the session and still told of, nothing handed
     * over. Once it is out its end is told. Then the new one is put in the session, what the old one held is handed
     * over ({@link MemberMaker.Staged#handOver}, a throw logged), and it arrives and is told of. No join rule is asked,
     * and what is kept for the owner stays as it is. One from the new one's arrival leaves it in the session, and the
     * listener is told of it all the same. Before the old one is touched, the new one is staged
     * ({@link MemberMaker#stage}): if that says no, the old one stays as it is, with its pack, and it is given back.
     * The old one may have been leaving by itself or put away: that mark ends with it. With no old companion this
     * makes one with the starting kit; the command never asks that, it answers the help.
     *
     * @return the new companion
     */
    public M fresh(UUID id, O owner) {
        if (!drained(id, false)) {
            // Nothing is made, nothing is handed over: the caller is told, and a login that waits stays waiting.
            say("fresh waits: a body of this owner's earlier companion is not out of the world yet");
            throw new IllegalStateException("a body of this owner's earlier companion is not out of the world yet");
        }
        pendingLogin.remove(id);
        Seated<O, M> old = companions.get(id);
        OwnerSeat<O> seat = new OwnerSeat<>(owner);
        M made = old == null ? maker.make(seat) : maker.makeFresh(seat, old.member());
        Optional<MemberMaker.Staged> staged = old == null ? Optional.empty() : maker.stage(made, old.member());
        if (old != null && staged.isEmpty()) {
            // The old one still has the word on everything it holds; the staged copies are thrown away with `made`.
            say("fresh stopped: the maker gave no hand-over (no stage step, or the new companion could not be given"
                    + " all of the old one's pack); the old one stays");
            return old.member();
        }
        if (old != null) {
            tellListener(old.member()::beforeItsEndIsTold);
            // Told after the removal worked: a removal that throws leaves the old one here, so its events must go on.
            old.member().remove();
            tellEnded(id, SessionListener.Ended.FRESH);
            companions.remove(id);
        }
        waiting.remove(id);
        away.remove(id);
        guard.forget(id);
        Seated<O, M> companion = new Seated<>(made, seat);
        companions.put(id, companion);
        gate(id, made);
        // Committed: it is in the session, so it arrives and the listener is told whatever the hand-over threw, also an
        // Error. An owner whose companion the listener was not told of has no record written any more.
        EachTried steps = new EachTried();
        staged.ifPresent(handOver -> steps.run(() -> handOver(handOver)));
        steps.run(companion.member()::arriveBesideOwner);
        steps.run(() -> tellMade(id, companion, SessionListener.Made.FRESH));
        steps.run(() -> say("made fresh"));
        steps.passOn();
        return companion.member();
    }

    /**
     * An owner has left: their companion's last place is read, the companion leaves the session and its body the world,
     * by the same take-out a trouble uses, then the place is kept for the owner, or what was kept is forgotten if they
     * stood nowhere this visit. In that order: the body leaves the world before the place is worked out. A
     * body that throws as it is taken out is logged as that, and nothing from this visit is
     * kept; a throw before it, while the last place is read, is the leaving's trouble and keeps nothing either. That
     * body is kept in memory, by owner, and taken out again every {@link Resurrection#TRY_EVERY_TICKS} ticks, at the
     * server's stop and before the owner's next companion is made (issue 447). Nothing
     * for an owner with no companion: what was kept for them stays.
     */
    public void left(UUID id) {
        pendingLogin.remove(id);
        if (withNobody.remove(id)) {
            tellListener(() -> listener.leftWithNobody(id));
        }
        boolean hadOne = companions.containsKey(id);
        Optional<RuntimeException> trouble;
        try {
            trouble = contain(id, "leaving", () -> leave(id));
        } catch (Error taken) {
            // The companion is out by then, and the Error goes on to the caller: an earlier visit's place is no
            // more use than after any other trouble of a leave (issue 454). An owner with no companion keeps what
            // was kept for them.
            if (hadOne) {
                kept.remove(id);
            }
            throw taken;
        }
        if (trouble.isPresent()) {
            kept.remove(id);
        }
    }

    /**
     * An owner has left because a second login of the same account took their place: their companion is not taken out.
     * The body stays in the world where it stands, with all it carries; nothing is kept or forgotten, the listener is
     * told that it waits and not that it ended (the companion has not), and the guard forgets the companion as on
     * every way out. The companion is paused once, after the wait is recorded and the guard has forgotten it and
     * before the listener is told ({@link SessionMember#pause}): whatever its body is doing that no tick would end
     * stops, and a throw is logged as a trouble, the companion waiting all the same. From now on the companion is not
     * ticked and their owner is asked nothing, until the owner's new login joins ({@link #keep}) or the wait reaches
     * the limit given to the session: at the first tick at or over it the companion has an ordinary leave
     * ({@link #left}), after one log line. A limit of zero is the rule off: this is an ordinary leave. Nothing for an
     * owner with no companion, such as one whose join threw, as with an ordinary leave. For one already waiting,
     * which no adapter should ask, a programming error is logged and nothing changes: a wait keeps its first time.
     *
     * <p>One put away has no body to pause, and one leaving or put away is told to nobody as waiting; it is not tried
     * again to put it away while its owner is gone.
     */
    public void leftForSecondLogin(UUID id) {
        if (secondLoginWait.isZero() || !companions.containsKey(id)) {
            left(id);
        } else if (waiting.containsKey(id)) {
            report("left for a second login refused: already waiting; nothing changes",
                    new IllegalStateException("a programming error"));
        } else {
            waiting.put(id, clock.instant());
            guard.forget(id);
            say("left for a second login: the companion waits");
            if (!isPutAway(id)) {
                pause(companions.get(id).member());
            }
            if (toldOf.contains(id) && !away.containsKey(id)) {
                tellListener(() -> listener.waits(id));
            }
        }
    }

    /** The companion stops what its body is doing; a throw is logged as a trouble and it waits all the same. */
    private void pause(M member) {
        try {
            member.pause();
        } catch (RuntimeException trouble) {
            report("pausing it as the wait begins threw; the companion waits all the same", trouble);
        }
    }

    /**
     * An owner's companion leaves by itself, its owner still here: it stays in the session, not ticked, and is put away
     * once its body is confirmed out of the world ({@link SessionMember#putAway}). The first try is made now; if it does
     * not work, one trouble is logged, its owner is told once that it is still trying, and it is tried again each tick
     * ({@link #tick}). Once put away: the guard forgets it, the listener is told and its owner hears so, each on its
     * own, so that one that throws is logged and changes nothing.
     *
     * <p>For one that waits for a second login, or is leaving or put away already, which no adapter should ask, a
     * programming error is logged and nothing changes: an owner who is not here is not left.
     *
     * @return false if this owner has no companion, and nothing was done
     */
    public boolean putAway(UUID id, PutAwayLines lines) {
        Seated<O, M> companion = companions.get(id);
        if (companion == null) {
            return false;
        }
        if (waiting.containsKey(id) || away.containsKey(id)) {
            report("putting it away refused: it waits for its owner, or is leaving already; nothing changes",
                    new IllegalStateException("a programming error"));
            return true;
        }
        puttingsAway++;
        away.put(id, new Away(puttingsAway, lines, false));
        say(LEAVES_LINE);
        try {
            companion.member().startsToLeave();
        } catch (RuntimeException trouble) {
            report("telling it that it leaves threw; it leaves all the same", trouble);
        }
        tryToPutAway(id, companion).ifPresent(trouble -> {
            report(NOT_AWAY_YET_LINE, trouble);
            tell(companion.seat(), lines.notYet());
        });
        return true;
    }

    /** One try at putting away a companion that is leaving: empty if it is put away now, else what went wrong. */
    private Optional<RuntimeException> tryToPutAway(UUID id, Seated<O, M> companion) {
        boolean out;
        try {
            out = companion.member().putAway();
        } catch (RuntimeException trouble) {
            return Optional.of(trouble);
        }
        if (!out) {
            return Optional.of(new IllegalStateException("its body is still in the world"));
        }
        Away now = away.computeIfPresent(id, (same, leaving) -> leaving.once());
        if (now == null) {
            // It ended meanwhile, by something its own try set off: there is nobody to put away.
            return Optional.empty();
        }
        guard.forget(id);
        say(PUT_AWAY_LINE);
        if (toldOf.contains(id)) {
            tellListener(() -> listener.isPutAway(id, now.number()));
        }
        tell(companion.seat(), now.lines().away());
        return Optional.empty();
    }

    /**
     * Brings an owner's companion back, if it is put away by the putting away of this number ({@link #putAwayNumber}):
     * it is ticked again, and its own tick makes a body when one may be made. The listener is told. Each putting away
     * has a number of its own, so a return asked for at an earlier one, or asked for twice, does nothing. Nothing
     * either for one still leaving, or whose owner is gone for a second login.
     *
     * @return true if it was brought back
     */
    public boolean comeBack(UUID id, long number) {
        OptionalLong putAwayBy = putAwayNumber(id);
        if (putAwayBy.isEmpty() || putAwayBy.getAsLong() != number || waiting.containsKey(id)) {
            return false;
        }
        away.remove(id);
        try {
            companions.get(id).member().comesBack();
        } catch (RuntimeException trouble) {
            report("telling it that it comes back threw; it comes back all the same", trouble);
        }
        try {
            say(COMES_BACK_LINE);
        } catch (RuntimeException logFailed) {
            // A line that cannot be written must not stop the loop from being told.
        }
        if (toldOf.contains(id)) {
            tellListener(() -> listener.cameBack(id));
        }
        return true;
    }

    /** The number of the putting away this owner's companion is put away by; empty if it is not, or still leaving. */
    public OptionalLong putAwayNumber(UUID id) {
        Away now = away.get(id);
        return now != null && now.confirmed() ? OptionalLong.of(now.number()) : OptionalLong.empty();
    }

    public boolean isPutAway(UUID id) {
        return putAwayNumber(id).isPresent();
    }

    /** True while this owner's companion leaves by itself and its body is not yet confirmed out of the world. */
    public boolean isLeaving(UUID id) {
        return away.containsKey(id) && !isPutAway(id);
    }

    private void leave(UUID id) {
        Seated<O, M> companion = companions.get(id);
        if (companion == null) {
            return;
        }
        Optional<Standing> stood = companion.member().lastPlace();
        if (takeOut(id, SessionListener.Ended.LEFT)) {
            joinRule.keep(stood).ifPresentOrElse(place -> kept.put(id, place), () -> kept.remove(id));
        } else {
            // Issue 454: the visit's place is not kept, and the place of an earlier visit is no longer where it stood.
            kept.remove(id);
        }
    }

    /**
     * One server tick for each companion, over a copy of the owners' ids: one taken out meanwhile is not ticked. A
     * companion whose tick throws stays ({@link #troubleInItsTick}). One waiting for a second login's owner is not
     * ticked: it is left to wait, or, at or over the limit by the session's clock, has its ordinary leave. One leaving
     * by itself is not ticked either: its putting away is tried again. One put away is left alone.
     */
    public void tick() {
        if (!notRemoved.isEmpty() && ticksToDrain-- <= 0) {
            ticksToDrain = Resurrection.TRY_EVERY_TICKS - 1;
            List.copyOf(notRemoved.keySet()).forEach(this::drainRound);
        }
        Instant now = clock.instant();
        for (UUID id : List.copyOf(companions.keySet())) {
            Seated<O, M> companion = companions.get(id);
            Instant since = waiting.get(id);
            if (since != null) {
                if (!now.isBefore(since.plus(secondLoginWait))) {
                    say("their owner did not come back in time");
                    left(id);
                }
            } else if (isLeaving(id)) {
                tryToPutAway(id, companion);
            } else if (companion != null && !away.containsKey(id)) {
                guard.tick(id, companion.member()::tick);
                replaceIfAsked(id, companion);
            }
        }
    }

    /**
     * Right after a companion's guarded tick, also when it threw: asked once whether it asks to be replaced
     * ({@link SessionMember#asksToBeReplaced}); a throw is logged and it is not replaced. Nothing is done if it is no
     * longer the owner's companion in the session, as when it left during its own tick.
     */
    private void replaceIfAsked(UUID id, Seated<O, M> old) {
        if (companions.get(id) != old || away.containsKey(id)) {
            // It left during its own tick, or was taken out or put away: it must not come back by this.
            return;
        }
        boolean asks;
        try {
            asks = old.member().asksToBeReplaced();
        } catch (RuntimeException trouble) {
            report("asking whether it asks to be replaced threw; it is not replaced", trouble);
            return;
        }
        if (asks) {
            replace(id, old);
        }
    }

    /**
     * A new companion takes the place of one that could not recover ({@link MemberMaker#makeInPlaceOf}). Empty or a
     * throw: the old one stays as it is, still ticked, the log says once that it did not work, the owner is told
     * nothing. Otherwise the listener is told the old one ended, the new one sits in the old one's seat, the listener is
     * told it was made, the old one is removed on its own (a throw is logged), and one line is logged and the owner told
     * theirs. What is kept and the guard's memory of the trouble stay as they are, so the owner is not told of the
     * trouble again.
     */
    private void replace(UUID id, Seated<O, M> old) {
        if (!drained(id, false)) {
            return;
        }
        Optional<MemberMaker.Replacement<M>> replacement;
        try {
            replacement = maker.makeInPlaceOf(old.seat(), old.member());
        } catch (RuntimeException trouble) {
            report(NOT_REPLACED_LINE, trouble);
            return;
        }
        if (replacement.isEmpty()) {
            say(NOT_REPLACED_LINE + ": nothing took its place");
            return;
        }
        tellEnded(id, SessionListener.Ended.REPLACED);
        Seated<O, M> next = new Seated<>(replacement.get().member(), old.seat());
        companions.put(id, next);
        gate(id, next.member());
        tellMade(id, next, SessionListener.Made.REPLACED);
        try {
            old.member().remove();
        } catch (RuntimeException trouble) {
            report("taking the old companion out after replacing it threw; it is kept and taken out again", trouble);
            keepDebt(id, old.member());
        }
        say(REPLACED_LINE);
        tell(next.seat(), replacement.get().ownerLine());
    }

    /**
     * The server stops: every companion is taken out, each on its own, so that one that throws does not end the sweep.
     * Every kept place is forgotten, and nothing is written anywhere. A leave that comes after it finds no companion
     * and does nothing.
     */
    public void stopping() {
        kept.clear();
        for (UUID id : List.copyOf(companions.keySet())) {
            takeOut(id, SessionListener.Ended.SERVER_STOP);
        }
        pendingLogin.clear();
        withNobody.clear();
        List.copyOf(notRemoved.keySet()).forEach(id -> drained(id, false));
    }

    /** The owner's companion, if they have one. */
    public Optional<M> companionOf(UUID id) {
        return Optional.ofNullable(companions.get(id)).map(Seated::member);
    }

    /** Every companion, as they are now. */
    public List<M> all() {
        return companions.values().stream().map(Seated::member).toList();
    }

    /** Where this owner's companion stood when the owner last left, if that is kept. */
    public Optional<Standing> keptPlaceOf(UUID id) {
        return Optional.ofNullable(kept.get(id)).map(JoinRule.Kept::stood);
    }

    public boolean hasCompanion(UUID id) {
        return companions.containsKey(id);
    }

    public int companions() {
        return companions.size();
    }

    /**
     * Called by the guard on the first throw of a companion's tick: logged, and their owner told; the companion is
     * kept, to be ticked again. It must not throw itself.
     */
    private void troubleInItsTick(UUID id, RuntimeException trouble) {
        report("its tick threw; the other companions carry on, and this is not logged again while it lasts", trouble);
        Seated<O, M> companion = companions.get(id);
        if (companion != null) {
            tell(companion.seat(), JoinLines.inTrouble(words.name()));
        }
    }

    /**
     * Empty if the work ran through; else what it threw, which is logged and takes that companion out, also if the log
     * throws too. An {@link Error} takes the companion out as well, so that none stays half made and is ticked, and
     * then goes on to the caller.
     */
    private Optional<RuntimeException> contain(UUID id, String doing, Runnable work) {
        try {
            work.run();
            return Optional.empty();
        } catch (RuntimeException trouble) {
            try {
                report(doing + " threw; the companion is taken out", trouble);
            } finally {
                takeOut(id, SessionListener.Ended.LEFT);
            }
            return Optional.of(trouble);
        } catch (Error trouble) {
            try {
                takeOut(id, SessionListener.Ended.LEFT);
            } catch (RuntimeException | Error second) {
                if (second != trouble) {
                    trouble.addSuppressed(second);
                }
            }
            throw trouble;
        }
    }

    /** A line for an owner; one who throws as they are told is logged, and nothing else changes. */
    private void tell(Owner owner, String line) {
        try {
            owner.tell(line);
        } catch (RuntimeException trouble) {
            report("telling their owner threw", trouble);
        }
    }

    /**
     * The owner's companion, if any, leaves the session and the guard forgets it, always; then the listener is told, if
     * it was told of them; then their body is taken out of the world, whatever the listener or the log threw, and a
     * throw there is logged and nothing more is tried.
     *
     * @return false only if the body threw as it was taken out, so a leave keeps nothing from this visit
     */
    private boolean takeOut(UUID id, SessionListener.Ended how) {
        Seated<O, M> companion = companions.remove(id);
        waiting.remove(id);
        away.remove(id);
        guard.forget(id);
        boolean bodyIsOut;
        try {
            if (companion != null) {
                tellListener(companion.member()::beforeItsEndIsTold);
            }
            tellEnded(id, how);
        } finally {
            bodyIsOut = companion == null || takesTheBodyOut(id, companion.member());
        }
        return bodyIsOut;
    }

    private boolean takesTheBodyOut(UUID id, M member) {
        try {
            member.remove();
            return true;
        } catch (RuntimeException trouble) {
            // The line is as it was, for the checks that read it; the body is kept and tried again (issue 447).
            report("taking the body out threw; it is kept and taken out again", trouble);
            keepDebt(id, member);
            return false;
        }
    }

    /** Every body of this member is made through the owner's debts: none is made while one stands (issue 447). */
    private void gate(UUID id, M member) {
        member.gateBodiesOn(() -> drained(id, false));
    }

    private void keepDebt(UUID id, M member) {
        notRemoved.computeIfAbsent(id, owner -> new ArrayList<>()).add(new Debt<>(member));
        ticksToDrain = 0;
    }

    /** One round of retries for this owner; their waiting login, if any, is joined once the last body is out. */
    private void drainRound(UUID id) {
        if (drained(id, true)) {
            O login = pendingLogin.remove(id);
            if (login != null) {
                joined(id, login);
            }
        }
    }

    /**
     * Tries once more to take out the bodies of this owner's companions whose removal threw, with the proof of a
     * putting away ({@link SessionMember#removeBodyAgain}). True if none stands now. Logged: once when one is out, and
     * once when one still stands after a minute of rounds; no line for each try. A round is counted only when
     * {@code isARound}, not for a login's or the stop's try.
     */
    private boolean drained(UUID id, boolean isARound) {
        List<Debt<M>> waiting = notRemoved.get(id);
        if (waiting == null) {
            return true;
        }
        waiting.removeIf(debt -> {
            boolean gone;
            try {
                gone = debt.member.removeBodyAgain();
            } catch (RuntimeException stillThere) {
                gone = false;
            }
            if (gone) {
                say("a body that could not be taken out is out of the world now");
                return true;
            }
            if (isARound && ++debt.rounds == STILL_THERE_AFTER_ROUNDS) {
                say("a body that could not be taken out still stands after a minute of tries");
            }
            return false;
        });
        if (waiting.isEmpty()) {
            notRemoved.remove(id);
        }
        return waiting.isEmpty();
    }

    private void handOver(MemberMaker.Staged staged) {
        try {
            staged.handOver();
        } catch (RuntimeException trouble) {
            report("handing over to the new companion threw; it goes on as it is", trouble);
        }
    }

    private void tellMade(UUID id, Seated<O, M> companion, SessionListener.Made how) {
        toldOf.add(id);
        withNobody.remove(id);
        tellListener(() -> listener.made(id, companion.member(), companion.seat(), how));
    }

    private void tellEnded(UUID id, SessionListener.Ended how) {
        if (toldOf.remove(id)) {
            tellListener(() -> listener.ended(id, how));
        }
    }

    private void tellListener(Runnable telling) {
        try {
            telling.run();
        } catch (RuntimeException trouble) {
            report("telling the listener threw", trouble);
        }
    }

    private void say(String event) {
        log.line(words.line(event));
    }

    private void report(String event, RuntimeException trouble) {
        log.trouble(words.line(event), trouble);
    }
}
