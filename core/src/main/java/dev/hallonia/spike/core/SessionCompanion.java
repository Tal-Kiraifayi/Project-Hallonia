package dev.hallonia.spike.core;

import java.util.List;
import java.util.Optional;
import java.util.function.Consumer;
import java.util.function.Function;

/**
 * One owner's companion in the session ({@link CompanionSession}), as far as it goes yet: the core's presence of its
 * body, and the pose that follows its owner's sneaking. It does not walk, follow, fight, carry a pack, answer a command
 * or come back after a death: a dead companion stays gone until their owner leaves and joins again, the dead body
 * referenced and its id held until the owner leaves, a throw takes the companion out, or the server stops. A companion
 * whose tick keeps throwing is given a new body where it stands, and if that does not help, a new companion takes its
 * place ({@link BodyReset}).
 *
 * @param <B> the body, as the core's rules see it
 */
public final class SessionCompanion<B extends BodyLife & BodyState & BodyPose> implements SessionMember {
    private final BodyPresence<B> presence;
    private final Posture posture;
    private final BodyReset<B> reset;
    /** The trouble of its tick: a replacement goes on with its old companion's, so that nothing loops. */
    private final BodyTrouble trouble;
    private boolean asksToBeReplaced;

    private SessionCompanion(String name, Owner owner, Ground ground, BodyMaker<B> maker, Consumer<B> onBodyMade,
            Consumer<String> say, BodyTrouble trouble) {
        this.presence = new BodyPresence<>(name, owner, ground, maker, say, new PlatformBodyChanges<>(onBodyMade),
                made -> new NoDeathReturn());
        this.posture = new Posture(owner, () -> false, say);
        this.trouble = trouble;
        this.reset = new BodyReset<>(name, presence, owner, say, trouble, () -> asksToBeReplaced = true);
    }

    /**
     * The maker of these companions for a session.
     *
     * @param words the session's own
     * @param bodies the body maker for a companion of this name, asked for once for each companion
     * @param ground the ground each companion's presence looks for a place on
     * @param onBodyMade what the platform does with each new body, called once for each body made, with that body: the
     *     first, one at a kept place, and one made again after a body went with its chunk
     * @param log where each line goes, whole
     * @return a maker that can also replace a companion ({@link MemberMaker#makeInPlaceOf}): the new one stands where
     *     the old one stood, with its health, goes on with its trouble, and has what the platform does with a new body
     *     done for it ({@code onBodyMade}), which for this companion is all there is to hand over
     */
    public static <O extends Owner, B extends BodyLife & BodyState & BodyPose>
            MemberMaker<O, SessionCompanion<B>> maker(SessionWords words,
            Function<String, ? extends BodyMaker<B>> bodies, Ground ground, Consumer<B> onBodyMade,
            Consumer<String> log) {
        Consumer<String> say = event -> log.accept(words.line(event));
        return new MemberMaker<>() {
            @Override
            public SessionCompanion<B> make(OwnerSeat<O> owner) {
                return new SessionCompanion<>(words.name(), owner, ground, bodies.apply(words.name()), onBodyMade,
                        say, new BodyTrouble());
            }

            @Override
            public Optional<Replacement<SessionCompanion<B>>> makeInPlaceOf(OwnerSeat<O> owner,
                    SessionCompanion<B> old) {
                SessionCompanion<B> next = new SessionCompanion<>(words.name(), owner, ground,
                        bodies.apply(words.name()), onBodyMade, say, old.trouble);
                if (!next.presence.takeThePlaceOf(old.presence, () -> {
                })) {
                    return Optional.empty();
                }
                return Optional.of(new Replacement<>(next, JoinLines.replaced(words.name())));
            }

            @Override
            public Optional<Staged> stage(SessionCompanion<B> next, SessionCompanion<B> old) {
                return Optional.of(Staged.nothingToKeep());
            }
        };
    }

    @Override
    public void arrive(List<JoinRule.Place> tries, Optional<Standing> keptPlace) {
        presence.arrive(arrival -> arrival.aimOnJoining(tries, keptPlace));
    }

    @Override
    public void arriveBesideOwner() {
        presence.arrive(Arrival::aimBesideOwner);
    }

    @Override
    public Optional<Standing> lastPlace() {
        return presence.lastPlace();
    }

    /**
     * Its part of a server tick: the presence first, every tick; then, only with a live body for the rest of the tick,
     * the pose, as a part ({@link TickParts}). A missing or dead body is never posed. Asleep is always false: the
     * session's companion does not sleep. The presence is not counted, as on Paper: there may be no body. A tick in
     * which the pose threw counts one toward a new body, a clean one counts clean ({@link BodyReset}); what the pose
     * threw leaves the tick all the same, for the session to report, and a throw from the reset is added to it.
     */
    @Override
    public void tick() {
        if (!presence.tick()) {
            return;
        }
        TickParts parts = new TickParts();
        parts.run(() -> presence.body().ifPresent(body -> posture.update(body, false, false)));
        boolean threw = parts.countedPartThrew();
        parts.run(() -> reset.count(threw));
        parts.finish();
    }

    @Override
    public boolean asksToBeReplaced() {
        boolean asks = asksToBeReplaced;
        asksToBeReplaced = false;
        return asks;
    }

    /**
     * Nothing: the session's companion does not walk, jump, eat, work, raise a shield or sleep, so there is nothing its
     * body is doing that no tick would end. Its pose follows its owner's sneaking and is set by a tick only.
     */
    @Override
    public void pause() {
    }

    /** Nothing: the session's companion has no screens. */
    @Override
    public void startsToLeave() {
    }

    /** The body only: the session's companion does nothing else that would have to end first ({@link #pause}). */
    @Override
    public boolean putAway() {
        return presence.putAway();
    }

    /** Nothing: the next tick makes its body. */
    @Override
    public void comesBack() {
    }

    @Override
    public void remove() {
        presence.remove(body -> {
        });
    }

    @Override
    public boolean removeBodyAgain() {
        return presence.takeOutAgain();
    }

    @Override
    public void gateBodiesOn(java.util.function.BooleanSupplier earlierBodiesOut) {
        presence.gateBodiesOn(earlierBodiesOut);
    }

    public Optional<B> body() {
        return presence.body();
    }

    /**
     * What the platform does with each new body, and nothing more of the companion changes with its body yet: it has no
     * pack, steering or fight in the session. A throw from the platform's part is not caught here.
     */
    private static final class PlatformBodyChanges<B> implements BodyPresence.BodyChanges<B> {
        private final Consumer<B> onBodyMade;

        PlatformBodyChanges(Consumer<B> onBodyMade) {
            this.onBodyMade = onBodyMade;
        }

        @Override
        public void bodyMade(B body) {
            onBodyMade.accept(body);
        }

        @Override
        public void remaking(B body) {
        }

        @Override
        public void leavingWithItsArea(Standing stood, B body) {
        }

        @Override
        public void lettingGo(B body) {
        }
    }

    /** No return after a death in the session yet: it is never under way. */
    private static final class NoDeathReturn implements BodyPresence.DeathReturn {
        @Override
        public void tick() {
        }

        @Override
        public boolean isUnderway() {
            return false;
        }

        /** Nothing in the session asks it: the session has no come command. */
        @Override
        public String comeLine() {
            throw new IllegalStateException("Nothing asks this session for the come line: it has no come command");
        }
    }
}
