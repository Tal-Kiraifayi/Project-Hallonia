package dev.hallonia.spike.core;

import java.util.Locale;
import java.util.Optional;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.Predicate;
import java.util.function.Supplier;

/**
 * A companion's one body: making it, losing it with its area, letting it go when the companion dies, and taking it
 * out, with where the body stood when its area unloaded, the health the body had then, and the count of the companion's
 * time away. This class holds the handle to the body and the place kept from an unload, and nothing else stands for the
 * companion's presence: their presence is worked out here, each time it is asked, from what this class holds
 * ({@link Presence#answer}), because the game changes their presence in two ways they do not see until their own tick
 * (the area unloads; the body is killed).
 *
 * <p>A body found gone with its chunk while the ground reads that chunk loaded is a suspect loss: a real unload almost
 * never gives one, and a platform that keeps reading a live body as gone gives one every tick. The making of the next
 * body after a run of them is slowed, never stopped ({@link RemakeBackoff}, decision 10): the first 16 in a row are
 * remade at once, then each next body waits, 20 ticks doubling to 400; the body that reads gone is still taken out on
 * the tick it is found. A body that stays 100 ticks, a real loss, a death or a new presence ends the run. The log says
 * once when a run is first slowed and once when a slowed run ends because a body stayed; neither is told in chat.
 *
 * <p>A body the world refuses as it is made, as when another plugin cancels its spawn ({@link BodyMaker#make} answers
 * empty), was never there: it is not logged as spawned or unloaded, and is no suspect loss. The log and the owner are
 * told once ({@link RefusedBody}), and the next body waits by the same steps, from the first refusal on
 * ({@link RemakeBackoff#refused}). Once a body has stayed, a later refusal is told again.
 *
 * <p>Each new body is made by the adapter ({@link BodyMaker}). What a body's coming and going means for the rest of the
 * companion is passed in ({@link BodyChanges}), and so is what happens while they are dead ({@link DeathReturn}); this
 * class knows nothing else of them.
 *
 * @param <B> the adapter's handle to one body
 */
public final class BodyPresence<B extends BodyLife & BodyState> {
    /** The log line for an unloaded body starts with this; the headless checks match by it. */
    public static final String UNLOADED_PREFIX = "unloaded with its chunk";
    /** Logged once, on the suspect loss that first slows a run of them (decision 10). */
    public static final String SLOWED_LINE =
            "its body keeps reading as gone where it stands: the next body waits, longer each time, until one stays";
    /** Logged once, when a slowed run ends because a body stayed 100 ticks (decision 10). */
    public static final String STAYS_AGAIN_LINE =
            "its body stays again where it stands: the next loss is remade at once";

    /** How many of its ticks, 5 seconds of them, a body that could not be dressed at a return is tried again on. */
    public static final int DRESSING_TRIES = 100;

    /** What a body's coming and going means for the rest of the companion, in the order this class asks. */
    public interface BodyChanges<B> {
        /**
         * A new body is made, at the health it starts with: what was the last body's is forgotten, and the new one is
         * watched.
         */
        void bodyMade(B body);

        /**
         * Right after {@link #bodyMade}: what the new body wears and holds is put on it. Apart from it, because a
         * companion can live in a body that could not be dressed, and not in one it was not bound to: a return after
         * a death is over all the same when this throws, and then this is asked again on the companion's next ticks
         * ({@link #DRESSING_TRIES}), when they may be doing something already (issue 432). Nothing by default.
         */
        default void dress(B body) {
        }

        /**
         * Asked before a body that could not be dressed at a return is dressed again: false while dressing it would
         * end what it is doing, such as a meal. It is then asked on the next tick, and that tick is no try.
         */
        default boolean mayDressAgain(B body) {
            return true;
        }

        /**
         * The body is being made again where it stands, before it is taken out: what it was doing stops, and what it
         * holds goes back, as for a body going with its area. It is called because something is failing, so a part of
         * the companion that throws here must not stop the new body from being made. The companion's health is kept
         * by this class; the rest of the companion carries on.
         */
        void remaking(B body);

        /** The body is going with its area, before it is taken out: what it was doing stops, as at {@code stood}. */
        void leavingWithItsArea(Standing stood, B body);

        /**
         * On the companion's first tick dead, before their next body is aimed at home: what the body was doing is
         * dropped.
         */
        void lettingGo(B body);
    }

    /** What happens while the companion is dead, from their first tick dead until they are back. */
    public interface DeathReturn {
        /** Call every tick the body is dead. */
        void tick();

        /** True from their first tick dead until they are back. */
        boolean isUnderway();

        /** What their owner hears on {@code /companion come} while they are dead. */
        String comeLine();
    }

    /** The name of the companion whose body it is, which every body and every line it tells carries. */
    private final String name;
    private final Owner owner;
    private final Consumer<String> say;
    /** Asked whether the chunk where a body stood is loaded, on the tick it is found gone and at a try in a run. */
    private final Ground ground;
    private final BodyMaker<B> maker;
    private final BodyChanges<B> changes;
    private final Arrival arrival;
    private final DeathReturn deathReturn;
    private final TimeAway timeAway = new TimeAway();
    /** The health its last body had, when it went with its chunk or its owner left, for its next body. */
    private final KeptHealth keptHealth = new KeptHealth();
    /** The run of suspect losses, and how long the next body waits; in memory only, so a new presence has none. */
    private final RemakeBackoff remakes = new RemakeBackoff();
    /** What is said while the world refuses its body. */
    private final RefusedBody refusal;
    /** While dead: whether the wait after a refused body holds the return's try on this tick. */
    private boolean returnWaits;
    private B body;
    /** Where its body stood when its chunk was unloaded with it; null otherwise. */
    private Standing stoodWhenUnloaded;
    /**
     * A body a return made, could not bind the companion to and could not take out either, or a new body of a
     * replacement that could not be taken out again (issue 454, on the presence that stays in the session); null
     * otherwise, as nearly always. No other body is made, and no replacement tried, while it is there.
     */
    private B leftOver;
    /**
     * The one gate every making of a body passes (issue 447): asks whether the owner's earlier bodies, that could not
     * be taken out, are out of the world now. By default there is none to wait for.
     */
    private BooleanSupplier earlierBodiesOut = () -> true;
    /** The body that could not be dressed as the companion returned, until it is or its tries are over; else null. */
    private B undressed;
    private int dressingTriesLeft;
    /** The steps of a body that stands that threw, each cause logged once and no more than a few (issue 442). */
    private final ThrownCauses stepsThatThrew = new ThrownCauses();
    /** What the tries of a body without a death have thrown ({@link #tryForABody}), told as a death's are. */
    private final ThrownCauses makingsThatThrew = new ThrownCauses();
    /** Ticks until the next try for a body after one threw; 0 means the next tick tries. */
    private int ticksToTryAgain;

    /**
     * @param deathReturn makes what happens while they are dead, given this presence: asked last, once the rest is
     *     made
     */
    public BodyPresence(String name, Owner owner, Ground ground, BodyMaker<B> maker, Consumer<String> say,
                        BodyChanges<B> changes, Function<BodyPresence<B>, DeathReturn> deathReturn) {
        this.name = name;
        this.owner = owner;
        this.say = say;
        this.ground = ground;
        this.maker = maker;
        this.changes = changes;
        this.refusal = new RefusedBody(name, owner, say);
        this.arrival = new Arrival(name, owner, ground, say);
        this.deathReturn = deathReturn.apply(this);
    }

    /**
     * Before its first body: that one starts at this health, as the companion's last body had it when its owner left
     * (the stored record's), and not at its greatest.
     */
    public void firstBodyStartsAt(double health) {
        keptHealth.keep(health);
    }

    /** The session's gate for the bodies of this owner's earlier companions ({@link #makeBody}). */
    public void gateBodiesOn(BooleanSupplier earlierBodiesOut) {
        this.earlierBodiesOut = earlierBodiesOut;
    }

    private void requireEarlierBodiesOut() {
        if (!earlierBodiesOut.getAsBoolean()) {
            throw new IllegalStateException("a body of this owner's earlier companion is not out of the world yet");
        }
    }

    /**
     * The first body, aimed where {@code firstPlace} says; none yet while there is no ground there to stand on, or
     * while the world refuses it.
     */
    public void arrive(Consumer<Arrival> firstPlace) {
        firstPlace.accept(arrival);
        spawnBody();
    }

    /**
     * Where its body stands now, or where it stood when its chunk was unloaded, even if its own tick has not yet seen
     * it go; empty while it is dead or has not appeared. Their owner's leaving keeps this, for the join rule to weigh
     * when the owner joins again (the Epic 0 design, decision 38).
     */
    public Optional<Standing> lastPlace() {
        return switch (presence()) {
            case HERE -> Optional.of(body.standing());
            case AWAY -> Optional.of(body != null ? body.standing() : stoodWhenUnloaded);
            case NOT_ARRIVED, DEAD -> Optional.empty();
        };
    }

    /**
     * The one answer to what the companion's presence is ({@link Presence#answer}), from the four facts this holds.
     * Away is asked first: a body gone with its area is away even while the companion still refers to it, before their
     * own tick has seen it go; not arrived is then only for a companion that has not yet had a body. A body removed
     * with health above 0 is dead to the game but away to this answer.
     */
    public Presence presence() {
        boolean hasBody = body != null;
        return Presence.answer(hasBody, hasBody && wasUnloaded(body), hasBody && body.isDead(),
                stoodWhenUnloaded != null);
    }

    /**
     * True while its body has gone with an unloaded chunk and waits for that chunk, even before its own tick has seen
     * it.
     */
    public boolean waitsUnloaded() {
        return presence() == Presence.AWAY;
    }

    /** The error while the world refusing the body is why there is none: what the AI app is told. */
    public Optional<KnownError> error() {
        return refusal.error();
    }

    /**
     * What their owner is told while the world refusing the body is why there is none: the answer to a typed word then,
     * in place of the line for a body away or not arrived. Empty when there is a body, or none for another reason.
     */
    public Optional<String> refusedLine() {
        return refusal.line();
    }

    /**
     * What their owner is told, each time they give one, when an order to follow or to hold is not taken: that the
     * companion is too far away or waits for ground, or that the world refuses its body ({@link #refusedLine}). Empty
     * if the order is taken: also while the companion is dead, who keeps it over the return.
     */
    public Optional<String> whyNoOrderIsTaken() {
        return switch (presence()) {
            case AWAY -> Optional.of(refusedLine().orElse(DeathLines.tooFarAwayLine(name)));
            case NOT_ARRIVED -> Optional.of(refusedLine().orElse(Arrival.waitingLine(name)));
            case HERE, DEAD -> Optional.empty();
        };
    }

    /** The current body; empty before it has arrived. A new one replaces it each time it returns after dying. */
    public Optional<B> body() {
        return Optional.ofNullable(body);
    }

    /**
     * The body's part of one game tick: one gone with its chunk is noticed, and a live one still there counts toward
     * ending a run of suspect losses ({@link RemakeBackoff#stayedATick}); with no body a new one is tried, once any wait
     * after a suspect loss or a refused body is over ({@link #mayTryForABody}); then the time away is counted from what
     * is true after that, so the tick a body is made counts as back ({@link #tellIfTooFarAway}); then waiting to
     * return while dead.
     * True if there is a live body for the rest of the tick; false with no body, or a dead one.
     */
    public boolean tick() {
        if (body != null && wasUnloaded(body)) {
            lostWithItsChunk();
        } else if (body != null && !body.isDead()) {
            stayedATick();
        }
        // Only a body that was undressed before this tick is dressed again in it, as the death's return is: the tick
        // that makes the body has had its one try.
        B toDressAgain = undressed;
        if (body == null && mayTryForABody()) {
            tryForABody();
        }
        tellIfTooFarAway();
        if (body == null) {
            return false;
        }
        if (body.isDead()) {
            returnWaits = !remakes.mayTry();
            deathReturn.tick();
            return false;
        }
        if (toDressAgain == body && undressed == body) {
            dressAgain();
        }
        return true;
    }

    /** A live body is still there: counted toward the end of a run, and until a refusal may be told again. */
    private void stayedATick() {
        if (remakes.stayedATick()) {
            say.accept(STAYS_AGAIN_LINE);
        }
        refusal.stayedATick();
    }

    /**
     * A try for a body on the companion's own tick, with the pace and the telling of a death's return
     * ({@link Resurrection#tick}): a try that throws, with nothing standing, is tried again in
     * {@link Resurrection#TRY_EVERY_TICKS} ticks; the first throw goes on to the caller, a later one only has a line
     * in the log if its cause is new, as many as {@link ThrownCauses#MOST}. A body that stands ends that. No ground
     * there is no throw: that is asked on each tick, as before.
     */
    private void tryForABody() {
        if (ticksToTryAgain > 0) {
            ticksToTryAgain--;
            return;
        }
        try {
            spawnBody();
        } catch (RuntimeException threw) {
            ticksToTryAgain = Resurrection.TRY_EVERY_TICKS - 1;
            makingsThatThrew.tell(threw, "making the body", "a new body threw again, for another cause: ", say);
        }
    }

    /**
     * One more try at dressing a body that could not be dressed as it was made. The log has said so for that throw; a
     * try that throws for another cause is logged once, and so is giving up after {@link #DRESSING_TRIES} tries.
     */
    private void dressAgain() {
        if (!changes.mayDressAgain(body)) {
            return;
        }
        dressingTriesLeft--;
        try {
            changes.dress(body);
            undressed = null;
            stepsThatThrew.clear();
        } catch (RuntimeException threw) {
            if (stepsThatThrew.isNew(threw)) {
                new TickParts().run(() -> say.accept("dressing it again threw: " + threw));
            }
            if (dressingTriesLeft == 0) {
                undressed = null;
                new TickParts().run(() -> say.accept("giving up dressing the new body after " + DRESSING_TRIES
                        + " tries"));
                stepsThatThrew.clear();
            }
        }
    }

    /**
     * While they are dead or in their return ({@link #isDeadOrReturning}): their owner is told the come line
     * ({@link DeathReturn#comeLine}), the one place that line is made, and this is true; otherwise nothing is told. If
     * the last try to bring them back was refused by the world, they are told that they are dead and why there is no
     * body.
     */
    public boolean tellsItIsDeadOrReturning() {
        if (!isDeadOrReturning()) {
            return false;
        }
        owner.tell(refusal.line()
                .map(why -> DeathLines.join(DeathLines.deathNotice.fill(DeathLines.Values.of(name)), why))
                .orElseGet(deathReturn::comeLine));
        return true;
    }

    /**
     * At their owner's word: brought beside them at once, if there is ground there to stand on. In play the one way,
     * with {@code /companion fresh}, that the companion is put beside their owner (owner, 2026-12-05, asked which
     * arrivals may still place their companion beside them: "Only on /companion come"); a join may put the companion
     * beside their owner too, by the Epic 0 design's decision 38 (owner, 2026-12-08, of that ruling: "I didn't want
     * them constantly moving to in front of me no matter what was happening during the early tests"). With no body,
     * their last one unloaded with a chunk far off, a body is made beside their owner; a body gone with its chunk that
     * the companion's own tick has not yet seen is taken for gone first, as their tick would, and never for dead. A
     * body there is moved by {@code moveBody}, true if it was moved. True if they were brought; false, and nothing
     * done, with no ground there, or while they are dead, in their return: then their owner is told that they are dead
     * and when they come back, or what holds them ({@link DeathReturn#comeLine}). They count as dead by their body
     * ({@link #isDeadOrReturning}), so from the tick they are killed, before their first tick dead. A body is
     * made at once even while the next body waits after a run of suspect losses; that does not end the run, so if the
     * platform still misreads, the next loss waits again (decision 10). A body the world refuses is no body: false,
     * and their owner is told so each time they call.
     */
    public boolean comeToOwner(Predicate<Standing> moveBody) {
        if (body != null && wasUnloaded(body)) {
            lostWithItsChunk();
        }
        if (tellsItIsDeadOrReturning()) {
            return false;
        }
        Optional<Standing> place = arrival.placeNow();
        if (place.isEmpty()) {
            return false;
        }
        if (body == null) {
            boolean stands = makeBody(place.get());
            if (!stands) {
                refusal.refusedOnCome();
            }
            return stands;
        }
        return moveBody.test(place.get());
    }

    /**
     * The companion is gone: their body, if they have one, is taken out of the world, after {@code beforeTakingOut}.
     */
    public void remove(Consumer<B> beforeTakingOut) {
        TickParts parts = new TickParts();
        parts.run(() -> {
            if (body != null) {
                beforeTakingOut.accept(body);
                body.takeOutOfTheWorld();
            }
        });
        parts.run(this::takeOutTheLeftOver);
        parts.finish();
    }

    /** The health kept for the next body, read without using it up (the stored record's); empty: nothing is kept. */
    public java.util.OptionalDouble keptHealth() {
        return keptHealth.peek();
    }

    /**
     * Its health for the stored record: the body's while it lives, what is kept for its next body while it has none
     * (read without using it up); empty: full, as for a body to come after its death (the record's page, section 2).
     */
    public java.util.OptionalDouble healthToStore() {
        if (presence() == Presence.DEAD) {
            return java.util.OptionalDouble.empty();
        }
        if (body != null && body.isInTheWorld() && !body.isDead()) {
            return java.util.OptionalDouble.of(body.health());
        }
        return keptHealth();
    }

    /**
     * One try at taking the companion's body out of the world for a companion that is put away
     * ({@link CompanionSession#putAway}), who comes back beside their owner at the health they went with. True once no
     * living body of theirs is in the world; false, or a throw, and nothing forgotten: try again, with the health read
     * again then.
     *
     * <p>A body, in the world or gone with its area before any tick has seen it go, is really taken out, also when it
     * already reads as gone: on Paper a body in a chunk kept below full would be valid again when that chunk is full
     * ({@link #wasUnloaded}). It counts as out once the world no longer has it. So does a body whose taking out threw,
     * if it stood in the world before and does not after; one that did not stand there before proves nothing by not
     * standing there after, so it is tried again. None of what is said and done for a body gone with its area is, and
     * no suspect loss is counted. With no body, the health kept from an unload stays kept. In all of these the next
     * body is aimed beside the owner, a time away and a run of suspect losses end with nothing said.
     *
     * <p>Dead: nothing is done, and the answer is true. The dead body stays referenced and the count of the return
     * stands still until the companion is ticked again. Only a body the return left over goes out first
     * ({@link #spawnBodyAsAsked}). A living body is taken out whatever the return says of itself.
     */
    public boolean putAway() {
        if (isDeadOrReturning()) {
            takeOutTheLeftOver();
            return true;
        }
        takeOutTheLeftOver();
        if (body != null) {
            double health = body.health();
            if (!takenOut(body)) {
                return false;
            }
            keptHealth.keep(health);
            body = null;
            undressed = null;
        }
        stoodWhenUnloaded = null;
        arrival.aimBesideOwner();
        timeAway.tick(false);
        remakes.startOver();
        refusal.startOver();
        ticksToTryAgain = 0;
        makingsThatThrew.clear();
        stepsThatThrew.clear();
        return true;
    }

    /**
     * True while they are dead, from the tick they are killed until they are back: read from their body, which stays
     * referenced until the next one is made. The return is not asked: the body has the word.
     */
    public boolean isDeadOrReturning() {
        return presence() == Presence.DEAD;
    }

    /** Takes a body out; true if the world let it go, also when it threw after that, which is logged. */
    private boolean takenOut(B going) {
        boolean stood = going.isInTheWorld();
        try {
            going.takeOutOfTheWorld();
        } catch (RuntimeException trouble) {
            if (!stood || going.isInTheWorld()) {
                throw trouble;
            }
            say.accept("taking its body out threw after the world let it go; it counts as out: " + trouble);
        }
        return !going.isInTheWorld();
    }

    /**
     * A new body where the body stands, facing as it faces, at the health it has, for a companion whose tick keeps
     * failing ({@link BodyTrouble}). True if one was made. False, and nothing done, with no body, a body gone from the
     * world (its own tick finds it gone, {@link #tick}), a dead body, or a return after death underway: a dead
     * companion is never brought back by this, only by their return. The rest of the companion is told first
     * ({@link BodyChanges#remaking}). Then the new body is made at that standing, not through {@link Arrival}, at the
     * old one's health and never more than its own greatest, and only then is the old one taken out, all in one tick:
     * whatever throws before that takes the new one out again and leaves the companion the body they had. A
     * body the world refuses ({@link BodyMaker#make}), or one that does not read as in it, leaves it too: then
     * the answer is false. It is no loss: {@link RemakeBackoff} is not touched, no time away is counted, and nothing
     * is said to the owner here. What
     * is on the body itself and is not its health, absorption, potion effects, fire and movement, is not kept: the next
     * body starts without them, as a body that went with its chunk does.
     */
    public boolean remakeInPlace() {
        if (body == null || !body.isInTheWorld() || body.isDead() || body.health() <= 0.0
                || deathReturn.isUnderway()) {
            return false;
        }
        if (!earlierBodiesOut.getAsBoolean()) {
            return false;
        }
        takeOutTheLeftOver();
        B old = body;
        Standing place = old.standing();
        double health = old.health();
        changes.remaking(old);
        Optional<B> made = maker.make(place);
        if (made.isEmpty()) {
            return false;
        }
        B next = made.get();
        try {
            if (!next.isInTheWorld()) {
                next.takeOutOfTheWorld();
                return false;
            }
            next.setHealth(Math.min(health, next.greatestHealth()));
            old.takeOutOfTheWorld();
        } catch (RuntimeException notReplaced) {
            rollBack(next, notReplaced);
            throw notReplaced;
        }
        body = next;
        undressed = null;
        takeOn(body);
        say.accept("body spawned");
        return true;
    }

    /**
     * Takes the place of another presence's body, for a companion that takes the place of one whose tick keeps failing
     * even with a new body ({@link BodyTrouble}). This presence has no body yet. True if it has one now, the old
     * presence none. False, and nothing done, in the cases {@link #remakeInPlace} answers false for, for the old
     * presence. In this order, as {@link #remakeInPlace}: the old side is told ({@link BodyChanges#remaking}); the new
     * body is made at the old one's standing; the world must take it and it must be in the world, else it is out
     * again and the answer is false; it is given the old one's health, never more than its own greatest; the old body
     * is taken out of the world. A throw up to here takes the new body out again, leaves the old presence its body,
     * and goes to the caller. After that nothing is undone: this presence holds the new body and the old one holds
     * none, so that ending the old companion cannot take the new body out. Then {@code handOver} runs, then this side
     * is told ({@link BodyChanges#bodyMade}), each on its own: a throw from either is logged and the other still
     * runs. The new body is the companion's body all the same. What is on the body itself and is not its health is not
     * kept.
     *
     * @param handOver what the caller hands over from the old companion to the new one once the new body stands
     */
    public boolean takeThePlaceOf(BodyPresence<B> old, Runnable handOver) {
        if (body != null) {
            throw new IllegalStateException("a presence that has a body cannot take the place of another");
        }
        if (!earlierBodiesOut.getAsBoolean()) {
            return false;
        }
        old.takeOutTheLeftOver();
        B oldBody = old.body;
        if (oldBody == null || !oldBody.isInTheWorld() || oldBody.isDead() || oldBody.health() <= 0.0
                || old.deathReturn.isUnderway()) {
            return false;
        }
        Standing place = oldBody.standing();
        double health = oldBody.health();
        old.changes.remaking(oldBody);
        Optional<B> made = maker.make(place);
        if (made.isEmpty()) {
            return false;
        }
        B next = made.get();
        try {
            if (!next.isInTheWorld()) {
                next.takeOutOfTheWorld();
                return false;
            }
            next.setHealth(Math.min(health, next.greatestHealth()));
            oldBody.takeOutOfTheWorld();
        } catch (RuntimeException notReplaced) {
            old.rollBack(next, notReplaced);
            throw notReplaced;
        }
        old.body = null;
        body = next;
        say.accept("body spawned");
        afterTakingThePlace("handing over", handOver);
        afterTakingThePlace("telling the new body's companion", () -> takeOn(next));
        return true;
    }

    /** A step after the new body stands: a throw is logged and nothing is undone. */
    private void afterTakingThePlace(String step, Runnable work) {
        try {
            work.run();
        } catch (RuntimeException trouble) {
            say.accept(step + " after taking the place of the old body threw; nothing is undone: " + trouble);
        }
    }

    /**
     * On death it drops what it was doing, and forgets what waited: a dead body neither sleeps, eats nor works.
     * It comes back where {@code home} tries: the home try (the owner's respawn point or the world's spawn, or beside
     * the owner when they are away from home, {@link HomeArrival}).
     * A death ends any run of suspect losses, with nothing said. What it was doing that would not stop is logged, and
     * the rest of its death goes on as ever: where it comes back, and what its owner is told.
     */
    public void letGo(Supplier<Arrival.Attempt> home) {
        contained("as it died, letting go", () -> changes.lettingGo(body));
        remakes.startOver();
        stepsThatThrew.clear();
        arrival.aimAt(home);
    }

    /**
     * After {@link #remove} threw (issue 447): the body a return left over and the body it has are taken out again,
     * with the proof {@link #putAway} asks: true only if the world no longer has them. A body that does not stand
     * proves nothing if its removal threw; no chunk is loaded to look. A throw means it may still be there.
     */
    public boolean takeOutAgain() {
        takeOutTheLeftOver();
        return body == null || takenOut(body);
    }

    /**
     * True if the body has gone with its chunk without being killed: no player is near enough to keep that chunk full.
     * What the game then does with the body is each platform's own. On Paper a chunk that drops below full keeps the
     * body, not valid and not ticking, and makes it valid again when it is full again; only a chunk unloaded outright
     * takes the body out of the world, and a body is never saved with the world, so a body found here is still there.
     * On NeoForge the chunk dropping below full saves the body with the chunk and removes it on the same tick, and the
     * saved copy, a new object with the same id, is refused by the mod as it is read back when the chunk is full again.
     * Either way {@link #lostWithItsChunk} takes it out.
     */
    private static boolean wasUnloaded(BodyLife body) {
        return !body.isInTheWorld() && body.health() > 0.0;
    }

    /**
     * It has not gone anywhere: it is not dead, and its next body goes where this one stood, once that is loaded again.
     * If it was following an owner now out of its reach, its owner is told once that it cannot keep up, and where it
     * waits: its steering may have had no tick to say so, and no body comes to say it while the chunk stays unloaded
     * ({@link BodyChanges#leavingWithItsArea}). That it is too far away is told later, if at all
     * ({@link #tellIfTooFarAway}). Nothing is said when it reappears. The body is taken out of the world before it is
     * let go: on Paper, left in a chunk kept below full, it would be valid again when that chunk is full, beside the
     * next body; on NeoForge the game has already removed it, so taking it out changes nothing in the game, and the
     * mod's adapter keeps its saved copy out when the chunk is full again ({@link #wasUnloaded}). Nobody sees it go: a
     * chunk below full is not sent to a player. Its health on this tick is kept for its next body ({@link #makeBody}).
     *
     * <p>The ground is asked, on this tick, whether the chunk where it stood is loaded. Not loaded is a real loss: it
     * ends any run of suspect losses. Loaded is a suspect loss, counted ({@link RemakeBackoff#suspectLoss}); on the one
     * that first slows a run, after today's lines, the log says so once ({@link #SLOWED_LINE}).
     */
    private void lostWithItsChunk() {
        stoodWhenUnloaded = body.standing();
        boolean chunkLoaded = ground.isChunkLoadedAt(stoodWhenUnloaded.at());
        Cell stood = stoodWhenUnloaded.at().cell();
        say.accept(String.format(Locale.ROOT, UNLOADED_PREFIX + ": waits at %d %d %d until that is loaded again",
                stood.x(), stood.y(), stood.z()));
        changes.leavingWithItsArea(stoodWhenUnloaded, body);
        keptHealth.keep(body.health());
        body.takeOutOfTheWorld();
        body = null;
        undressed = null;
        ticksToTryAgain = 0;
        arrival.aimWhereItStood(stoodWhenUnloaded);
        if (!chunkLoaded) {
            remakes.startOver();
        } else if (remakes.suspectLoss()) {
            say.accept(SLOWED_LINE);
        }
    }

    /**
     * With no body: whether a new one is tried on this tick. Not while the next body waits after a suspect loss or a
     * refused body. Once it may, in a run of suspect losses, the ground is asked whether the chunk where the last body
     * stood is still loaded: if not, the wait from here on is a real one, and the run ends with nothing said (decision
     * 10: the core has no chunk-load event and asks the ground at each try). Either way the arrival then tries as
     * before.
     */
    private boolean mayTryForABody() {
        if (!remakes.mayTry()) {
            return false;
        }
        if (remakes.inARun() && stoodWhenUnloaded != null && !ground.isChunkLoadedAt(stoodWhenUnloaded.at())) {
            remakes.startOver();
        }
        return true;
    }

    /**
     * Each of its ticks, from the tick it finds its body gone with its chunk: once it has been gone 10 seconds without
     * a break, its owner is told once that it is too far away; back sooner, nothing is said for that time away (the
     * owner, 2026-12-07, on when "too far away" is told: only once it has been gone 10 seconds; the loop contract, W3;
     * the counting is {@link TimeAway}'s). A time away ends when a body is back, however that came about: its area
     * loaded again, or {@code /companion come}. It ends with the companion too, when its owner leaves, and nothing is
     * said then. In a run of suspect losses it is told at most once, also when each new body reads in the world for a
     * tick before it reads gone and so starts a new time away (decision 10, question 2, the owner, 2026-12-21: "2
     * yes"). While the world refuses its body it is not away for being far: nothing is counted, nothing told here.
     */
    private void tellIfTooFarAway() {
        boolean away = presence() == Presence.AWAY && refusal.line().isEmpty();
        if (timeAway.tick(away) && remakes.mayTellTooFarAway()) {
            owner.tell(DeathLines.tooFarAwayLine(name));
        }
    }

    /**
     * A new body where it is aimed ({@link Arrival}). False, and no body, while there is no ground there to stand on or
     * the world refuses the body.
     */
    public boolean spawnBody() {
        return spawnAt(arrival.place());
    }

    /**
     * {@link #spawnBody} for a caller that paces its own tries ({@link Arrival#placeAsAsked}): the return after
     * a death, asked once in {@link Resurrection#TRY_EVERY_TICKS} ticks. A throw while making the body goes on to the
     * caller, the body still dead, and is tried again. Once the new body stands, its health, its dressing and the log
     * line run each on its own, and a throw in one is logged, never raised: the return is over. A dressing that threw
     * is tried again on each of the companion's next {@link #DRESSING_TRIES} ticks, until it is done, but not in a meal
     * ({@link BodyChanges#mayDressAgain}). The companion's binding to it ({@link BodyChanges#bodyMade}) must not fail:
     * if it throws, the new body is taken out again, the companion keeps the dead body it had, and the throw goes on to
     * the caller, so the return is tried again. If that body does not go out either, it goes before another is made, so
     * that there is never more than one (issue 432). A body the world refuses is no return: false, and the tries after
     * it wait by {@link RemakeBackoff#refused}'s steps, answered false with nothing asked meanwhile.
     */
    public boolean spawnBodyAsAsked() {
        return !returnWaits && spawnAt(arrival.placeAsAsked());
    }

    private boolean spawnAt(Optional<Standing> place) {
        if (place.isEmpty()) {
            refusal.isNoLongerWhy();
            return false;
        }
        boolean stands = makeBody(place.get());
        if (!stands) {
            refusal.refused();
        }
        return stands;
    }

    /**
     * The way the companion gets a body, but for {@link #remakeInPlace}: any body it had before is taken out of the
     * world first, so it never has
     * two (the return after death reaches this, while the companion still refers to its dead body). Every making of a
     * body goes through this one making (issue 442): the first body and a fresh companion's, the return after a death,
     * the return when the AI app talks again, and {@code /companion come}. Only the companion's own tick paces and
     * counts its tries ({@link #tryForABody}: the contact's return and a come after a putting away); the first body
     * that throws ends the join, and the session takes the companion out; a fresh one stays seated, and its own next
     * tick tries; a come typed by its owner is asked again by the owner. A tick whose throw reaches the
     * caller has no {@link #tellIfTooFarAway} that tick. Each step is on its own: a body a former making could not
     * take out goes first; the health, the dressing and the log are each contained, a throw in one logged (each cause
     * once, a few at most, {@link ThrownCauses}), never raised; the companion's binding ({@link BodyChanges#bodyMade})
     * must not fail: if it throws, the new body is taken out again, the companion keeps the body it had, the health
     * kept from an unload is kept for the next try, and the throw goes on to the caller, who tries again ({@link
     * #tryForABody}, {@link Resurrection#tick}). If the new body does not go out either, it goes before another is
     * made, so that there is never more than one (issue 432). A dressing that threw is tried again on each of the
     * companion's next {@link #DRESSING_TRIES} ticks, until it is done, but not in a meal ({@link
     * BodyChanges#mayDressAgain}).
     *
     * <p>False, with nothing said, if the world refused the new body: none of the steps above is run, the health kept
     * stays kept, a dead companion keeps its dead body, and the next try waits ({@link RemakeBackoff#refused}). The
     * caller says so ({@link RefusedBody}).
     *
     * <p>Its health: a body that comes after one that went with its chunk starts at the health that body had on the
     * tick the companion found it gone, never more than the new body's maximum, however it comes: its area loaded
     * again, or {@code /companion come} (the owner, 2026-12-08: a hurt companion stays hurt when its area unloads and
     * loads again). That health is used once, then forgotten. Any other body starts at full health, the body's own
     * greatest: the first body after its owner joins (but for {@link #firstBodyStartsAt}), a fresh companion's, and the
     * return after death, which is at full health and fed, as a respawned player (the owner, 2026-12-08, on the health
     * of a returned body). The health is set before the rest of the companion is told of the new body ({@link
     * BodyChanges#bodyMade}), so a watch on its health does not take it for damage. Its hunger is the companion's and
     * carries over. What is on the body itself and is not its health, absorption and potion effects, is not kept: the
     * next body starts without them.
     */
    private boolean makeBody(Standing place) {
        requireEarlierBodiesOut();
        takeOutTheLeftOver();
        if (body != null) {
            body.takeOutOfTheWorld();
        }
        double keptBefore = keptHealth.kept();
        Optional<B> taken = maker.make(place);
        if (taken.isEmpty()) {
            remakes.refused();
            return false;
        }
        B made = taken.get();
        contained("the new body stands, but setting its health",
                () -> made.setHealth(keptHealth.startingHealth(made.greatestHealth())));
        keptHealth.forget();
        try {
            changes.bodyMade(made);
        } catch (RuntimeException unbound) {
            keptHealth.keep(keptBefore);
            rollBack(made, unbound);
            throw unbound;
        }
        body = made;
        refusal.isNoLongerWhy();
        stoodWhenUnloaded = null;
        ticksToTryAgain = 0;
        undressed = made;
        dressingTriesLeft = DRESSING_TRIES;
        contained("the new body stands, but dressing it", () -> {
            changes.dress(made);
            undressed = null;
        });
        contained("the new body stands, but logging it", () -> say.accept("body spawned"));
        makingsThatThrew.clear();
        if (undressed == null) {
            // A body that could not be dressed keeps what its steps threw, so that its retries do not log it again.
            stepsThatThrew.clear();
        }
        return true;
    }

    /** The rest of the companion is told of the new body, which is then dressed. */
    private void takeOn(B made) {
        changes.bodyMade(made);
        changes.dress(made);
    }

    /** One step of a death or of a body that stands: a throw is logged if its cause is new, and the log may throw. */
    private void contained(String step, Runnable run) {
        try {
            run.run();
        } catch (RuntimeException threw) {
            if (!stepsThatThrew.isNew(threw)) {
                return;
            }
            // Kept and dropped: with a log that throws nothing more can be said, and the rest goes on all the same.
            new TickParts().run(() -> say.accept(step + " threw: " + threw));
        }
    }

    /** Takes a body out that the companion could not be bound to; what that throws goes along with {@code unbound}. */
    private void rollBack(B made, RuntimeException unbound) {
        leftOver = made;
        TickParts undo = new TickParts();
        undo.run(this::takeOutTheLeftOver);
        undo.suppressInto(unbound);
    }

    /** Throws, and keeps it for the next try, if it is still in the world after this. */
    private void takeOutTheLeftOver() {
        if (leftOver == null) {
            return;
        }
        if (!takenOut(leftOver)) {
            throw new IllegalStateException("a body the companion could not be bound to does not leave the world");
        }
        leftOver = null;
    }
}
