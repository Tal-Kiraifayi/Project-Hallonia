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
 * The companions of the players on the server, one for each owner, by the owner's id, in memory: a restart forgets them,
 * as on Paper. One session serves the mod's play start; each of the mod's checks makes its own. It takes no game class:
 * the body maker for a name, the ground, the clock and where its log lines go are given, so a check or a test can give
 * its own.
 *
 * <p>No place is kept yet: every join aims the companion as the core's join rule aims it with nothing kept, beside
 * the owner, or failing that at the nearest standing place within 16 blocks of them, and a rejoin finds them there.
 *
 * <p>No {@link RuntimeException} a companion throws reaches the game. The tick runs each companion through the core's
 * {@link TickGuard}, over a copy of the owners' ids; a join and a leave each run inside one containment of their own.
 * Either way the trouble is logged and that companion is taken out ({@link #takeOut}): it leaves the session, then its
 * body is taken out of the world, inside a try of its own. The owner is told nothing; the server and the other owners
 * carry on. An {@link Error} still passes. A take-out that throws can leave a body in the world that no session refers
 * to, until its area unloads or the server stops.
 *
 * <p>Used by the NeoForge mod's play start only; the Paper plugin has a session of its own. The platform notes for what
 * this session does and does not do sit beside the mod's handlers that drive it ({@code DemoEvents}).
 *
 * @param <B> the body, as the core's rules see it
 */
public final class CompanionSession<B extends BodyLife & BodyState & BodyPose> {
    /** The one name every companion of the session carries. */
    private static final String NAME = "Ranger";
    private final Map<UUID, SessionCompanion<B>> companions = new HashMap<>();
    private final TickGuard<UUID> guard = new TickGuard<>(this::troubleInItsTick);
    private final Function<String, ? extends BodyMaker<B>> makerFor;
    private final Ground ground;
    private final JoinRule joinRule;
    private final Consumer<String> log;

    /**
     * @param makerFor the body maker for a companion of this name
     * @param ground the ground each companion's presence looks for a place on
     * @param clock the join rule's clock
     * @param log where each line goes, whole: "SPIKE|demo|Ranger|" and the event
     */
    public CompanionSession(Function<String, ? extends BodyMaker<B>> makerFor, Ground ground, InstantSource clock,
                            Consumer<String> log) {
        this.makerFor = makerFor;
        this.ground = ground;
        this.joinRule = new JoinRule(CompanionSettings.DEFAULTS, clock);
        this.log = log;
    }

    /**
     * An owner has joined: the join rule's answer is logged, the companion is put in the session and made to arrive,
     * then the owner is told the welcome line. In that order, as on Paper, so that a throw during the arrival leaves
     * the companion where the containment takes it out.
     */
    public void joined(UUID id, Owner owner) {
        contain(id, "joining", () -> join(id, owner));
    }

    private void join(UUID id, Owner owner) {
        takeOut(id);
        JoinRule.Aim aim = joinRule.aimOnJoining(Optional.empty(), owner.position());
        say(JoinLines.joining(aim));
        SessionCompanion<B> companion = new SessionCompanion<>(NAME, owner, ground, makerFor.apply(NAME), this::say);
        companions.put(id, companion);
        companion.arrive(aim.tries());
        owner.tell(JoinLines.welcome(NAME));
    }

    /**
     * An owner has left: their companion leaves the session and its body the world, by the same take-out a trouble
     * uses, so a body that throws as it is taken out is logged as that and nothing more is tried. Nothing for an owner
     * with none.
     */
    public void left(UUID id) {
        contain(id, "leaving", () -> takeOut(id));
    }

    /** One server tick for each companion, over a copy of the owners' ids: one taken out meanwhile is not ticked. */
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
     * Nothing is written anywhere. A leave that comes after it finds no companion and does nothing.
     */
    public void stopping() {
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

    /** Called by the guard on the first throw of a companion's tick; it must not throw itself. */
    private void troubleInItsTick(UUID id, RuntimeException trouble) {
        say("its tick threw; the companion is taken out: " + trouble);
        takeOut(id);
    }

    private void contain(UUID id, String doing, Runnable work) {
        try {
            work.run();
        } catch (RuntimeException trouble) {
            say(doing + " threw; the companion is taken out: " + trouble);
            takeOut(id);
        }
    }

    /**
     * The owner's companion, if any, leaves the session and the guard forgets it, always; then its body is taken out of
     * the world, and a throw there is logged and nothing more is tried.
     */
    private void takeOut(UUID id) {
        SessionCompanion<B> companion = companions.remove(id);
        guard.forget(id);
        if (companion == null) {
            return;
        }
        try {
            companion.remove();
        } catch (RuntimeException trouble) {
            say("taking the body out threw; nothing more is tried: " + trouble);
        }
    }

    private void say(String event) {
        log.accept("SPIKE|demo|" + NAME + "|" + event);
    }
}
