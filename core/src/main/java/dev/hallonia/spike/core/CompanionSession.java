package dev.hallonia.spike.core;

import java.time.InstantSource;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.function.Function;

/**
 * The companions of the players on the server, one for each owner, by the owner's id, in memory: a restart forgets
 * them. It takes no game class and names no platform: the companions' name, its log lines' prefix, the body maker for a
 * name, the ground, the clock and where its log lines go are given, so a check or a test can give its own.
 *
 * <p>Where a companion stood when their owner left is kept, by the owner's id, in memory: a leave reads the companion's
 * last place, takes the companion out, then keeps that place with the time by the join rule ({@link JoinRule#keep}),
 * or, if they stood nowhere this visit (dead, or never appeared), forgets what was kept for that owner. A join asks the
 * join rule with what is kept and gives the arrival the rule's places to try and the kept standing. A join does not
 * remove what is kept; the next leave replaces or forgets it. No other take-out, a trouble's, keeps or forgets
 * anything. A leave that throws, while the last place is read or while
 * the body is taken out, keeps nothing from this visit and leaves what was kept before. The stop forgets every kept
 * place: kept for as long as the server runs, no longer.
 *
 * <p>A join that finds the owner's companion still in the session keeps them (the owner's decision, 2026-12-17:
 * "Re-bind the existing one"): the same companion, body and all, answers the new login from then on. That is a join no
 * leave came before; after a leave there is no companion to find.
 *
 * <p>No {@link RuntimeException} a companion throws reaches the game. The tick runs each companion through the core's
 * {@link TickGuard}, over a copy of the owners' ids: a companion whose tick throws is kept, body and all, and ticked
 * again; the trouble is logged when it starts and their owner told once, not again while it lasts, and once more after
 * a clean tick and a new trouble. A join and a leave each run inside one containment of their own: the trouble is
 * logged and that companion is taken out ({@link #takeOut}): they leave the session, then their body is taken out of
 * the world, inside a try of its own; the owner whose join threw is told so, a leave's owner nothing. Every telling is
 * contained: an owner who throws as they are told is logged. The server and the other owners carry on. An {@link Error}
 * still passes. The log's consumer is trusted not to throw: a throw from it is not contained. A take-out that throws
 * can leave a body in the world that no session refers to, until its area unloads or the server stops.
 *
 * @param <B> the body, as the core's rules see it
 */
public final class CompanionSession<B extends BodyLife & BodyState & BodyPose> {
    /** The one name every companion of the session carries. */
    private final String name;
    /** What each log line starts with, before the name. */
    private final String linePrefix;
    private final Map<UUID, SessionCompanion<B>> companions = new HashMap<>();
    /** Where each owner's companion stood when the owner last left, with the time, as the join rule keeps it. */
    private final Map<UUID, JoinRule.Kept> kept = new HashMap<>();
    private final TickGuard<UUID> guard = new TickGuard<>(this::troubleInItsTick);
    private final Function<String, ? extends BodyMaker<B>> makerFor;
    private final Ground ground;
    private final JoinRule joinRule;
    private final Consumer<String> log;

    /**
     * @param name the one name every companion of the session carries, in its lines and given to the body maker
     * @param linePrefix what each log line starts with, before the name
     * @param makerFor the body maker for a companion of this name
     * @param ground the ground each companion's presence looks for a place on
     * @param clock the join rule's clock
     * @param log where each line goes, whole: the prefix, the name, "|" and the event (for example
     *     "SPIKE|demo|Ranger|body spawned")
     */
    public CompanionSession(String name, String linePrefix, Function<String, ? extends BodyMaker<B>> makerFor,
                            Ground ground, InstantSource clock, Consumer<String> log) {
        this.name = name;
        this.linePrefix = linePrefix;
        this.makerFor = makerFor;
        this.ground = ground;
        this.joinRule = new JoinRule(CompanionSettings.DEFAULTS, clock);
        this.log = log;
    }

    /**
     * An owner has joined: the join rule is asked with what is kept for them, its answer is logged, the companion is
     * put in the session and made to arrive at the rule's places, the kept standing among them, then the owner is told
     * the welcome line. In that order, so that a throw during the arrival leaves the companion where the
     * containment takes it out; the owner whose join threw is then told so. For an owner whose companion is still here,
     * none of that: see {@link #keep}.
     */
    public void joined(UUID id, Owner owner) {
        SessionCompanion<B> stillHere = companions.get(id);
        if (stillHere != null) {
            keep(stillHere, owner);
        } else if (!contain(id, "joining", () -> join(id, owner))) {
            tell(owner::tell, JoinLines.couldNotJoin(name));
        }
    }

    /**
     * The companion answers the new login, who is told the welcome line; a login who throws as they are told is logged.
     * Nothing else changes: no join rule asked, no body made or moved, what is kept and the guard's memory of a trouble
     * as they were. Nothing here takes the companion out.
     */
    private void keep(SessionCompanion<B> companion, Owner newLogin) {
        companion.answer(newLogin);
        say(JoinLines.STILL_HERE);
        tell(newLogin::tell, JoinLines.welcome(name));
    }

    private void join(UUID id, Owner owner) {
        Optional<JoinRule.Kept> keptForThem = Optional.ofNullable(kept.get(id));
        JoinRule.Aim aim = joinRule.aimOnJoining(keptForThem, owner.position());
        say(JoinLines.joining(aim));
        SessionCompanion<B> companion = new SessionCompanion<>(name, owner, ground, makerFor.apply(name), this::say);
        companions.put(id, companion);
        companion.arrive(aim.tries(), keptForThem.map(JoinRule.Kept::stood));
        owner.tell(JoinLines.welcome(name));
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

    private void leave(UUID id) {
        SessionCompanion<B> companion = companions.get(id);
        if (companion == null) {
            takeOut(id);
            return;
        }
        Optional<Standing> stood = companion.lastPlace();
        if (takeOut(id)) {
            joinRule.keep(stood).ifPresentOrElse(place -> kept.put(id, place), () -> kept.remove(id));
        }
    }

    /**
     * One server tick for each companion, over a copy of the owners' ids: one taken out meanwhile is not ticked. A
     * companion whose tick throws stays ({@link #troubleInItsTick}).
     */
    public void tick() {
        for (UUID id : List.copyOf(companions.keySet())) {
            SessionCompanion<B> companion = companions.get(id);
            if (companion != null) {
                guard.tick(id, companion::tick);
            }
        }
    }

    /**
     * The server stops: every companion is taken out, each on its own, so that one that throws does not end the sweep.
     * Every kept place is forgotten, and nothing is written anywhere. A leave that comes after it finds no companion
     * and does nothing.
     */
    public void stopping() {
        kept.clear();
        for (UUID id : List.copyOf(companions.keySet())) {
            takeOut(id);
        }
    }

    /** The owner's companion's body, if they have a companion and it has a body. */
    public Optional<B> bodyOf(UUID id) {
        return Optional.ofNullable(companions.get(id)).flatMap(SessionCompanion::body);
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
        say("its tick threw; the other companions carry on, and this is not logged again while it lasts: " + trouble);
        SessionCompanion<B> companion = companions.get(id);
        if (companion != null) {
            tell(companion::tell, JoinLines.inTrouble(name));
        }
    }

    /** True if the work ran through; false if it threw, which is logged and takes that companion out. */
    private boolean contain(UUID id, String doing, Runnable work) {
        try {
            work.run();
            return true;
        } catch (RuntimeException trouble) {
            say(doing + " threw; the companion is taken out: " + trouble);
            takeOut(id);
            return false;
        }
    }

    /** A line for an owner; one who throws as they are told is logged, and nothing else changes. */
    private void tell(Consumer<String> owner, String line) {
        try {
            owner.accept(line);
        } catch (RuntimeException trouble) {
            say("telling their owner threw: " + trouble);
        }
    }

    /**
     * The owner's companion, if any, leaves the session and the guard forgets it, always; then its body is taken out of
     * the world, and a throw there is logged and nothing more is tried.
     *
     * @return false only if the body threw as it was taken out, so a leave keeps nothing from this visit
     */
    private boolean takeOut(UUID id) {
        SessionCompanion<B> companion = companions.remove(id);
        guard.forget(id);
        if (companion == null) {
            return true;
        }
        try {
            companion.remove();
            return true;
        } catch (RuntimeException trouble) {
            say("taking the body out threw; nothing more is tried: " + trouble);
            return false;
        }
    }

    private void say(String event) {
        log.accept(linePrefix + name + "|" + event);
    }
}
