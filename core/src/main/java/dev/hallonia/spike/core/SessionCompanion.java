package dev.hallonia.spike.core;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.LongSupplier;
import java.util.function.Supplier;

/**
 * One owner's companion in the session ({@link CompanionSession}), as far as it goes yet: the core's presence of its
 * body, following its owner or holding its post ({@link Stance}), round what is in the way, and the pose that follows
 * its owner's sneaking. It opens doors once it was given its part in them ({@link #opensDoors}), and fights once it
 * was given its part in that ({@link #fights}), and wears what its pack holds once it was given one ({@link #carries}).
 * It is hungry, heals and eats once it was given what to eat ({@link #eats}); until then it may always sprint, and a
 * strike costs it nothing. Its owner can have it follow or hold ({@link #order}).
 *
 * <p>Killed, it comes back by itself ({@link Respawn}): at its owner's
 * home, or beside an owner who is away from it. Until then the dead body stays referenced and its id held, and the
 * next body is made only once that one is taken out, so there are never two; the owner's leaving, a throw that takes
 * the companion out and the server's stop end the return. A companion whose tick keeps throwing is given a new body
 * where it stands, and if that does not help, a new companion takes its place ({@link BodyReset}).
 *
 * @param <B> the body, as the core's rules see it
 */
public final class SessionCompanion<B extends BodyLife & BodyPose & SteeredBody> implements SessionMember {
    private final String name;
    private final Consumer<String> say;
    private final BodyPresence<B> presence;
    private final Posture posture;
    private final Owner owner;
    private final Stance stance;
    private final NoWayNotice noWay;
    private final Fight<Foe> fight;
    private final BodyReset<B> reset;
    /** The trouble of its tick: a replacement goes on with its old companion's, so that nothing loops. */
    private final BodyTrouble trouble;
    private boolean asksToBeReplaced;
    /** Made with each body ({@link BodyChangesHere#bodyMade}): null until the first. */
    private Steering steering;
    /** What gives each body's steering this companion's part in the doors; nothing until it has one. */
    private Consumer<Steering> doorsFor = made -> {
    };
    /** What makes of each body one that fights; one that sees nobody until it has its part in fights. */
    private Function<B, FightingBody<Foe>> fighterOf = body -> FightingBody.seeingNobody();
    /** Its body as the fight sees it, made with each body. */
    private FightingBody<Foe> fighter = FightingBody.seeingNobody();
    private Consumer<B> cubesTouch = body -> {
    };
    private Carried<B> carried = Carried.nothing();
    private Feeding<B> feeding = Feeding.nothing();
    /** Finds what it fights now: nothing, and nobody is asked, until it has its part in fights. */
    private Supplier<Optional<Foe>> looksRound = Optional::empty;

    private SessionCompanion(String name, Owner owner, Ground ground, WayTurns turns, BodyMaker<B> maker,
            Consumer<B> onBodyMade, ReturnWorld returnWorld, Consumer<String> say, BodyTrouble trouble) {
        this.name = name;
        this.say = say;
        this.owner = owner;
        this.stance = new Stance(owner);
        this.noWay = new NoWayNotice(name, owner, say);
        this.presence = new BodyPresence<>(name, owner, ground, maker, say,
                new BodyChangesHere(ground, turns, onBodyMade), made -> new Respawn(name, owner, returnWorld, ground,
                        say, made::letGo, made::spawnBodyAsAsked, () -> feeding.isBackFed()));
        this.fight = new Fight<>(say, () -> feeding.struck());
        this.posture = new Posture(owner, () -> false, say);
        this.trouble = trouble;
        this.reset = new BodyReset<>(name, presence, owner, say, trouble, () -> asksToBeReplaced = true);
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
     *     with a new body done for it ({@code onBodyMade}). Its pack is not handed over: that is its owner's, and the
     *     new one is given it as any companion is ({@link #carries})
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
     * every tick; then, only with a live body for the rest of the tick, the fight's cooldown, its hunger and the touch
     * of cubes, each of which can kill it; then what its owner changed in the worn and held slots is put on; then a
     * fight if something is after them or their owner, otherwise following or holding and a meal, and last the pose,
     * each as a part
     * ({@link TickParts}), in the order Paper's companion has them. A missing or dead
     * body is neither walked nor posed. Asleep is always false: the session's companion does not sleep. The presence
     * is not counted, as on Paper: there may be no body. A tick in which a part threw counts one toward
     * a new body, a clean one counts clean ({@link BodyReset}); what a part threw leaves the tick all the same, for
     * the session to report, and a throw from the reset is added to it.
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
        parts.run(fight::coolDown);
        feeding.tick(parts, steering);
        parts.run(() -> livingBody().ifPresent(cubesTouch));
        if (livingBody().isPresent()) {
            parts.run(this::dress);
            boolean fighting = fightOrFollow(parts);
            parts.run(() -> presence.body().ifPresent(body -> posture.update(body, fighting, steering.isWalking())));
        }
        boolean threw = parts.countedPartThrew();
        parts.run(() -> reset.count(threw));
        parts.finish();
    }

    /** Not in the middle of a meal, whose piece is in its hand: the meal dresses it as it ends. */
    private void dress() {
        if (carried.wasClicked()) {
            feeding.stopEating();
        }
        if (!feeding.isEating()) {
            presence.body().ifPresent(carried::dress);
        }
    }

    /**
     * One decision for the tick: true if something is fought. Looking that throws counts as no attacker; one that was
     * found is fought even if noting it throws; and with a fight that throws, it follows or holds. It eats only with
     * nothing to fight, and a meal under way ends before a fight. The meal has a limit of its own, so what it throws is
     * not counted toward a new body.
     */
    private boolean fightOrFollow(TickParts parts) {
        Optional<Foe> attacker = parts.ask(looksRound, Optional.empty());
        parts.run(() -> fight.noteOpponent(attacker));
        boolean fought = attacker.isPresent() && parts.ask(() -> {
            feeding.stopEating();
            fight.engage(fighter, steering, attacker.get(), stance.isFollowing());
            return true;
        }, false);
        if (attacker.isEmpty()) {
            parts.run(fighter::lowerShield);
        }
        if (!fought) {
            parts.run(() -> stance.followOrHold(steering, noWay));
        }
        if (attacker.isEmpty()) {
            parts.runUncounted(feeding::eat);
        }
        return attacker.isPresent();
    }

    /** Within the leash of its owner, the nearest that is after one it defends; past it, nothing. */
    private Optional<Foe> attackerNow() {
        return livingBody().filter(body -> stance.ownerWithinLeash(body.standing().at()))
                .flatMap(body -> fight.nearestAttacker(fighter));
    }

    private Optional<B> livingBody() {
        return presence.body().filter(body -> body.isInTheWorld() && !body.isDead());
    }

    @Override
    public boolean asksToBeReplaced() {
        boolean asks = asksToBeReplaced;
        asksToBeReplaced = false;
        return asks;
    }

    /**
     * Its body, if it has a living one in the world, stops where it is, eats no more and lowers its shield: no tick
     * comes to do so. Its pose follows its owner's sneaking and is set by a tick only.
     */
    @Override
    public void pause() {
        if (livingBody().isPresent()) {
            steering.stop();
            feeding.stopEatingAndKeep();
            fighter.lowerShield();
        }
    }

    @Override
    public void startsToLeave() {
        carried.shuts();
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

    /** The next tick makes its body. */
    @Override
    public void comesBack() {
        carried.opens();
    }

    @Override
    public void remove() {
        carried.shuts();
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

    /**
     * Follow or hold, from now on: kept over its death, a new body and a replacement. Its owner's leaving ends it: the
     * companion of their next join follows. An order of its owner's is asked about first ({@link #whyNoOrderIsTaken}).
     */
    public void order(Stance.Order newOrder) {
        stance.obeyed(newOrder);
    }

    /** What its owner is told when it takes no order now; empty if it takes one. */
    public Optional<String> whyNoOrderIsTaken() {
        return presence.whyNoOrderIsTaken();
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
     * From now on it fights what is after it, its owner or its owner's pets ({@link Fight}), within the leash
     * ({@link Stance#ownerWithinLeash}), and cubes hurt it by touch; until then neither.
     *
     * @param asFighter what makes of a body of its own one that fights: asked once for each body
     * @param touch has each cube that touches the body hurt it ({@link CubeTouch}); run once a tick for a living body
     */
    public void fights(Function<B, FightingBody<Foe>> asFighter, Consumer<B> touch) {
        fighterOf = asFighter;
        cubesTouch = touch;
        looksRound = this::attackerNow;
        presence.body().ifPresent(body -> fighter = asFighter.apply(body));
    }

    /** From now on it wears and holds what this pack has in its worn slots, its present body at once. */
    public void carries(Carried<B> pack) {
        carried = pack;
        presence.body().ifPresent(pack::dress);
    }

    /**
     * From now on it is hungry as a player is, heals when it is well fed, and eats out of this pack; until then none of
     * it. It starts fed: what it was before is its platform's to give back ({@link Nourishment#isAsItWent}).
     *
     * @param asEating what makes of a body of its own one that eats: asked once for each body
     */
    public <I> Nourishment<B, I> eats(Larder<I> larder, Foods<I> foods, Function<B, EatingBody<I>> asEating) {
        Nourishment<B, I> its = new Nourishment<>(name, presence, larder, foods, asEating, say, owner::tell);
        presence.body().ifPresent(its::hasBody);
        feeding = its;
        return its;
    }

    /** The mob it is fighting now, if any: for the checks. */
    public Optional<Foe> opponent() {
        return fight.opponent();
    }

    /**
     * Where it is on its way, for the doors that are closed behind it; empty with no living body in the world. An owner
     * has one companion, so it is known there by its owner's id. It names them as followed only while it follows them.
     */
    public Optional<OpenedDoors.Companion> onTheirWay(UUID ownerId) {
        return livingBody().map(body -> {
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
         * A new steering, a fight with nobody yet and its hunger's word of the new body, then the platform's
         * part and what it wears, in that order, so that a platform that throws leaves a companion that can walk. That
         * throw is not caught here.
         */
        @Override
        public void bodyMade(B body) {
            steering = new Steering(body, ground, () -> feeding.maySprint(), turns);
            doorsFor.accept(steering);
            fight.forgetOpponent();
            fighter = fighterOf.apply(body);
            feeding.hasBody(body);
            onBodyMade.accept(body);
            carried.dress(body);
        }

        /** A meal ends. The tick that remakes it has let it go of its walking, and if it is kept, the next one does. */
        @Override
        public void remaking(B body) {
            TickParts parts = new TickParts();
            parts.run(feeding::stopEating);
            logWhatWouldNotStop("for its new body", parts);
        }

        /**
         * An owner out of its reach by now is told that it cannot keep up, and a meal ends. A throw does not keep the
         * body here.
         */
        @Override
        public void leavingWithItsArea(Standing stood, B body) {
            TickParts parts = new TickParts();
            parts.run(() -> {
                if (stance.isFollowing() && steering != null) {
                    steering.whyOutOfReach(owner.position()).ifPresent(why -> noWay.leftBehind(stood.at(), why));
                }
            });
            parts.run(feeding::stopEating);
            logWhatWouldNotStop("as its area unloaded", parts);
        }

        private void logWhatWouldNotStop(String when, TickParts parts) {
            try {
                parts.finish();
            } catch (RuntimeException wouldNotStop) {
                new TickParts().run(() -> say.accept(when + ", something would not stop: " + wouldNotStop));
            }
        }

        /** A death ends the trouble of its tick and a meal, its piece back in the pack, as Paper's companion has it. */
        @Override
        public void lettingGo(B body) {
            reset.startOver();
            asksToBeReplaced = false;
            feeding.stopEating();
        }
    }
}
