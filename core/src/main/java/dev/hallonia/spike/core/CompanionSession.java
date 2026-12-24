package dev.hallonia.spike.core;

import java.time.Duration;
import java.time.Instant;
import java.time.InstantSource;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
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
 * visit and leaves what was kept before. The stop forgets every kept place: kept for as long as the server runs, no
 * longer.
 *
 * <p>A join that finds the owner's companion still in the session keeps them (the owner's decision, 2026-12-17:
 * "Re-bind the existing one"): the same companion, body and all, answers the new login from then on. That is a join no
 * leave came before; after a leave there is no companion to find.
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
    private final TickGuard<UUID> guard = new TickGuard<>(this::troubleInItsTick);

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
     * companion where the containment takes it out; the owner whose join threw is then told so. For an owner whose
     * companion is still here, none of that: see {@link #keep}.
     */
    public void joined(UUID id, O owner) {
        Seated<O, M> stillHere = companions.get(id);
        if (stillHere != null) {
            keep(id, stillHere, owner);
        } else if (!contain(id, "joining", () -> join(id, owner))) {
            tell(owner, JoinLines.couldNotJoin(words.name()));
        }
    }

    /**
     * The companion answers the new login, who is told the welcome line; a login who throws as they are told is logged.
     * Nothing else changes: no join rule asked, no body made or moved, what is kept and the guard's memory of a trouble
     * as they were. Nothing here takes the companion out. One that waited for a second login's owner waits no longer.
     */
    private void keep(UUID id, Seated<O, M> companion, O newLogin) {
        if (waiting.remove(id) != null && toldOf.contains(id)) {
            tellListener(() -> listener.isBack(id));
        }
        companion.seat().take(newLogin);
        say(JoinLines.STILL_HERE);
        tell(newLogin, words.welcome().apply(words.name()));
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
        return companion;
    }

    /**
     * The owner's companion, if any, is replaced by a new one, made beside the owner: the old one ended and removed,
     * then the new one put in the session, arrived and told of. No join rule is asked, and what is kept for the owner
     * stays as it is. A throw goes to the caller. One from the old companion as it is removed leaves it in the session,
     * its end told; one from the maker leaves the owner with no companion, so that their next join makes one; and one
     * from the new one's arrival leaves the new one in the session, not told of.
     *
     * @return the new companion
     */
    public M fresh(UUID id, O owner) {
        Seated<O, M> old = companions.get(id);
        if (old != null) {
            tellEnded(id, SessionListener.Ended.FRESH);
            old.member().remove();
            companions.remove(id);
        }
        waiting.remove(id);
        guard.forget(id);
        Seated<O, M> companion = seat(id, owner);
        companion.member().arriveBesideOwner();
        tellMade(id, companion, SessionListener.Made.FRESH);
        say("made fresh");
        return companion.member();
    }

    /**
     * An owner has left: their companion's last place is read, the companion leaves the session and its body the world,
     * by the same take-out a trouble uses, then the place is kept for the owner, or what was kept is forgotten if they
     * stood nowhere this visit. In that order: the body leaves the world before the place is worked out. A
     * body that throws as it is taken out is logged as that, nothing more is tried, and nothing from this visit is
     * kept; a throw before it, while the last place is read, is the leaving's trouble and keeps nothing either. Nothing
     * for an owner with no companion: what was kept for them stays.
     */
    public void left(UUID id) {
        contain(id, "leaving", () -> leave(id));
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
            pause(companions.get(id).member());
            if (toldOf.contains(id)) {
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

    private void leave(UUID id) {
        Seated<O, M> companion = companions.get(id);
        if (companion == null) {
            return;
        }
        Optional<Standing> stood = companion.member().lastPlace();
        if (takeOut(id, SessionListener.Ended.LEFT)) {
            joinRule.keep(stood).ifPresentOrElse(place -> kept.put(id, place), () -> kept.remove(id));
        }
    }

    /**
     * One server tick for each companion, over a copy of the owners' ids: one taken out meanwhile is not ticked. A
     * companion whose tick throws stays ({@link #troubleInItsTick}). One waiting for a second login's owner is not
     * ticked: it is left to wait, or, at or over the limit by the session's clock, has its ordinary leave.
     */
    public void tick() {
        Instant now = clock.instant();
        for (UUID id : List.copyOf(companions.keySet())) {
            Seated<O, M> companion = companions.get(id);
            Instant since = waiting.get(id);
            if (since != null) {
                if (!now.isBefore(since.plus(secondLoginWait))) {
                    say("their owner did not come back in time");
                    left(id);
                }
            } else if (companion != null) {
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
        if (companions.get(id) != old) {
            // It left the session during its own tick, or was taken out: it must not come back.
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
        tellMade(id, next, SessionListener.Made.REPLACED);
        try {
            old.member().remove();
        } catch (RuntimeException trouble) {
            report("taking the old companion out after replacing it threw; nothing more is tried", trouble);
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

    /** True if the work ran through; false if it threw, which is logged and takes that companion out. */
    private boolean contain(UUID id, String doing, Runnable work) {
        try {
            work.run();
            return true;
        } catch (RuntimeException trouble) {
            report(doing + " threw; the companion is taken out", trouble);
            takeOut(id, SessionListener.Ended.LEFT);
            return false;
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
     * it was told of them; then their body is taken out of the world, and a throw there is logged and nothing more is
     * tried.
     *
     * @return false only if the body threw as it was taken out, so a leave keeps nothing from this visit
     */
    private boolean takeOut(UUID id, SessionListener.Ended how) {
        Seated<O, M> companion = companions.remove(id);
        waiting.remove(id);
        guard.forget(id);
        tellEnded(id, how);
        if (companion == null) {
            return true;
        }
        try {
            companion.member().remove();
            return true;
        } catch (RuntimeException trouble) {
            report("taking the body out threw; nothing more is tried", trouble);
            return false;
        }
    }

    private void tellMade(UUID id, Seated<O, M> companion, SessionListener.Made how) {
        toldOf.add(id);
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
