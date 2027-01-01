package dev.hallonia.spike.core;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.LongSupplier;

/**
 * One owner's companion in the session ({@link CompanionSession}), as far as it goes yet: the core's presence of its
 * body, following its owner or holding its post ({@link Stance}), round what is in the way, and the pose that follows
 * its owner's sneaking. It opens doors once it was given its part in them ({@link #opensDoors}). It does not fight,
 * carry a pack or eat, so it may always sprint; it answers no command. Killed, it comes back by itself
 * ({@link Respawn}): at its owner's home, or beside an owner who is away from it. Until then the dead body stays
 * referenced and its id held, and the next body is made only once that one is taken out, so there are never two; the
 * owner's leaving, a throw that takes the companion out and the server's stop end the return. A companion whose tick
 * keeps throwing is given a new body where it stands, and if that does not help, a new companion takes its place
 * ({@link BodyReset}).
 *
 * @param <B> the body, as the core's rules see it
 */
public final class SessionCompanion<B extends BodyLife & BodyPose & SteeredBody> implements SessionMember {
    private final Consumer<String> say;
    private final BodyPresence<B> presence;
    private final Posture posture;
    private final Owner owner;
    private final Stance stance;
    private final NoWayNotice noWay;
    private final BodyReset<B> reset;
    /** The trouble of its tick: a replacement goes on with its old companion's, so that nothing loops. */
    private final BodyTrouble trouble;
    private boolean asksToBeReplaced;
    /** Made with each body ({@link BodyChangesHere#bodyMade}): null until the first. */
    private Steering steering;
    /** What gives each body's steering this companion's part in the doors; nothing until it has one. */
    private Consumer<Steering> doorsFor = made -> {
    };

    private SessionCompanion(String name, Owner owner, Ground ground, WayTurns turns, BodyMaker<B> maker,
            Consumer<B> onBodyMade, ReturnWorld returnWorld, Consumer<String> say, BodyTrouble trouble) {
        this.say = say;
        this.owner = owner;
        this.stance = new Stance(owner);
        this.noWay = new NoWayNotice(name, owner, say);
        this.presence = new BodyPresence<>(name, owner, ground, maker, say,
                new BodyChangesHere(ground, turns, onBodyMade), made -> new Respawn(name, owner, returnWorld, ground,
                        say, made::letGo, made::spawnBodyAsAsked, SessionCompanion::nothingToFeed));
        this.posture = new Posture(owner, () -> false, say);
        this.trouble = trouble;
        this.reset = new BodyReset<>(name, presence, owner, say, trouble, () -> asksToBeReplaced = true);
    }

    /** What coming back after a death means for the rest of it: nothing, as it has no hunger and no pack yet. */
    private static void nothingToFeed() {
    }

    /**
     * The maker of these companions for a session.
     *
     * @param words the session's own
     * @param bodies the body maker for a companion of this name, asked for once for each companion
     * @param ground the ground each companion's presence looks for a place on, and its way round over
     * @param turns the server's, shared by every companion's search for a way
     * @param onBodyMade what the platform does with each new body, called once for each body made, with that body: the
     *     first, one at a kept place, and one made again after a body went with its chunk
     * @param returnWorld what a dead companion's return asks of the game, for the owner in this seat
     * @param log where each line goes, whole
     * @return a maker that can also replace a companion ({@link MemberMaker#makeInPlaceOf}): the new one stands where
     *     the old one stood, with its health, goes on with its trouble and its order, and has what the platform does
     *     with a new body done for it ({@code onBodyMade}), which for this companion is all there is to hand over
     */
    public static <O extends Owner, B extends BodyLife & BodyPose & SteeredBody>
            MemberMaker<O, SessionCompanion<B>> maker(SessionWords words,
            Function<String, ? extends BodyMaker<B>> bodies, Ground ground, WayTurns turns, Consumer<B> onBodyMade,
            Function<OwnerSeat<O>, ReturnWorld> returnWorld, Consumer<String> log) {
        Consumer<String> say = event -> log.accept(words.line(event));
        return new MemberMaker<>() {
            @Override
            public SessionCompanion<B> make(OwnerSeat<O> owner) {
                return new SessionCompanion<>(words.name(), owner, ground, turns, bodies.apply(words.name()),
                        onBodyMade, returnWorld.apply(owner), say, new BodyTrouble());
            }

            @Override
            public Optional<Replacement<SessionCompanion<B>>> makeInPlaceOf(OwnerSeat<O> owner,
                    SessionCompanion<B> old) {
                SessionCompanion<B> next = new SessionCompanion<>(words.name(), owner, ground, turns,
                        bodies.apply(words.name()), onBodyMade, returnWorld.apply(owner), say, old.trouble);
                if (!next.presence.takeThePlaceOf(old.presence, () -> next.stance.obeyed(old.stance.order()))) {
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
     * Its part of a server tick: the body is let go of the last tick's walking ({@link Steering#letGo}); the presence,
     * every tick; then, only with a live body for the rest of the tick, following or holding, and last the pose, each
     * as a part ({@link TickParts}). A missing or dead body is neither walked nor posed. Asleep is always false: the
     * session's companion does not sleep. The presence is not counted, as on Paper: there may be no body. A tick in
     * which a part threw counts one toward a new body, a clean one counts clean ({@link BodyReset}); what a part threw
     * leaves the tick all the same, for the session to report, and a throw from the reset is added to it.
     */
    @Override
    public void tick() {
        if (steering != null) {
            steering.letGo();
        }
        if (!presence.tick()) {
            return;
        }
        TickParts parts = new TickParts();
        parts.run(() -> stance.followOrHold(steering, noWay));
        parts.run(() -> presence.body().ifPresent(body -> posture.update(body, false, steering.isWalking())));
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
     * Its body, if it has a living one in the world, stops where it is: no tick comes to stop it. Its pose follows its
     * owner's sneaking and is set by a tick only.
     */
    @Override
    public void pause() {
        if (presence.body().filter(body -> body.isInTheWorld() && !body.isDead()).isPresent()) {
            steering.stop();
        }
    }

    /** Nothing: the session's companion has no screens. */
    @Override
    public void startsToLeave() {
    }

    /**
     * Its walking ends first ({@link #pause}), in case its body cannot be taken out yet: that body stands. Trouble with
     * that does not keep the body in the world; it is thrown once the body was tried.
     */
    @Override
    public boolean putAway() {
        TickParts parts = new TickParts();
        parts.run(this::pause);
        boolean out = presence.putAway();
        parts.finish();
        return out;
    }

    /** Nothing: the next tick makes its body. */
    @Override
    public void comesBack() {
    }

    @Override
    public void remove() {
        presence.remove(body -> {
            if (steering != null) {
                steering.letGo();
            }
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

    /** Follow or hold, from now on. No command gives it in the session yet: the mod's checks do. */
    public void order(Stance.Order newOrder) {
        stance.obeyed(newOrder);
    }

    /** Its body's steering, for the checks; empty before its first body. Like its body, a new one with each. */
    public Optional<Steering> steering() {
        return Optional.ofNullable(steering);
    }

    /**
     * From now on it opens the wooden doors and fence gates on its way, as its owner may; until then none. What it was
     * refused is this companion's, and a new body goes on with it.
     *
     * @param serverTickNow one count of ticks for all worlds ({@link Steering#opensDoors})
     */
    public void opensDoors(DoorsOnTheWay itsDoors, LongSupplier serverTickNow) {
        doorsFor = made -> made.opensDoors(itsDoors, serverTickNow);
        steering().ifPresent(doorsFor);
    }

    /**
     * Where it is on its way, for the doors that are closed behind it; empty with no living body in the world. An owner
     * has one companion, so it is known there by its owner's id. It names them as followed only while it follows them.
     */
    public Optional<OpenedDoors.Companion> onTheirWay(UUID ownerId) {
        return presence.body().filter(body -> body.isInTheWorld() && !body.isDead()).map(body -> {
            WayRound.Heading heading = steering.heading();
            return new OpenedDoors.Companion(ownerId, body.standing().at(), heading.from(), heading.to(),
                    heading.ahead(), stance.isFollowing() ? Optional.of(ownerId) : Optional.empty());
        });
    }

    /** What a body's coming and going means for the rest of the companion: its steering, and the platform's part. */
    private final class BodyChangesHere implements BodyPresence.BodyChanges<B> {
        private final Ground ground;
        private final WayTurns turns;
        private final Consumer<B> onBodyMade;

        BodyChangesHere(Ground ground, WayTurns turns, Consumer<B> onBodyMade) {
            this.ground = ground;
            this.turns = turns;
            this.onBodyMade = onBodyMade;
        }

        /**
         * A new steering, then the platform's part, in that order, so that a platform that throws leaves a companion
         * that can walk. That throw is not caught here.
         */
        @Override
        public void bodyMade(B body) {
            steering = new Steering(body, ground, () -> true, turns);
            doorsFor.accept(steering);
            onBodyMade.accept(body);
        }

        /** Nothing: the tick that remakes it has let it go, and if it is kept, the next one does. */
        @Override
        public void remaking(B body) {
        }

        /** An owner out of its reach by now is told that it cannot keep up. A throw does not keep the body here. */
        @Override
        public void leavingWithItsArea(Standing stood, B body) {
            if (!stance.isFollowing() || steering == null) {
                return;
            }
            try {
                steering.whyOutOfReach(owner.position()).ifPresent(why -> noWay.leftBehind(stood.at(), why));
            } catch (RuntimeException wouldNotStop) {
                new TickParts().run(() -> say.accept("as its area unloaded, something would not stop: "
                        + wouldNotStop));
            }
        }

        /** A death ends the trouble of its tick, as Paper's companion has it; there is nothing else to drop yet. */
        @Override
        public void lettingGo(B body) {
            reset.startOver();
            asksToBeReplaced = false;
        }
    }
}
