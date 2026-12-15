package dev.hallonia.spike.core;

import java.util.Locale;
import java.util.Optional;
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
 * <p>Each new body is made by the adapter ({@link BodyMaker}). What a body's coming and going means for the rest of the
 * companion is passed in ({@link BodyChanges}), and so is what happens while they are dead ({@link DeathReturn}); this
 * class knows nothing else of them.
 *
 * @param <B> the adapter's handle to one body
 */
public final class BodyPresence<B extends BodyLife & BodyState> {
    /** What a body's coming and going means for the rest of the companion, in the order this class asks. */
    public interface BodyChanges<B> {
        /**
         * A new body is made, at the health it starts with: what was the last body's is forgotten, and the new one is
         * watched.
         */
        void bodyMade(B body);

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
    private final BodyMaker<B> maker;
    private final BodyChanges<B> changes;
    private final Arrival arrival;
    private final DeathReturn deathReturn;
    private final TimeAway timeAway = new TimeAway();
    /** The health its body had when it went with its chunk, for its next body. */
    private final KeptHealth keptHealth = new KeptHealth();
    private B body;
    /** Where its body stood when its chunk was unloaded with it; null otherwise. */
    private Standing stoodWhenUnloaded;

    /**
     * @param deathReturn makes what happens while they are dead, given this presence: asked last, once the rest is
     *     made
     */
    public BodyPresence(String name, Owner owner, Ground ground, BodyMaker<B> maker, Consumer<String> say,
                        BodyChanges<B> changes, Function<BodyPresence<B>, DeathReturn> deathReturn) {
        this.name = name;
        this.owner = owner;
        this.say = say;
        this.maker = maker;
        this.changes = changes;
        this.arrival = new Arrival(name, owner, ground, say);
        this.deathReturn = deathReturn.apply(this);
    }

    /** The first body, aimed where {@code firstPlace} says; none yet while there is no ground there to stand on. */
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

    /** The current body; empty before it has arrived. A new one replaces it each time it returns after dying. */
    public Optional<B> body() {
        return Optional.ofNullable(body);
    }

    /**
     * The body's part of one game tick: one gone with its chunk is noticed, and with no body a new one is tried; then
     * the time away is counted from what is true after that, so the tick a body is made counts as back
     * ({@link #tellIfTooFarAway}); then waiting to return while dead. True if there is a live body for the rest of the
     * tick; false with no body, or a dead one.
     */
    public boolean tick() {
        if (body != null && wasUnloaded(body)) {
            lostWithItsChunk();
        }
        if (body == null) {
            spawnBody();
        }
        tellIfTooFarAway();
        if (body == null) {
            return false;
        }
        if (body.isDead()) {
            deathReturn.tick();
            return false;
        }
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
     * and when they come back, or what holds them ({@link DeathReturn#comeLine}). They count as dead when their return
     * is underway, or, in the tick they are killed, before their first tick dead, when their body is still in the world
     * and dead.
     */
    public boolean comeToOwner(Predicate<Standing> moveBody) {
        if (body != null && wasUnloaded(body)) {
            lostWithItsChunk();
        }
        if (deathReturn.isUnderway() || body != null && body.isDead()) {
            owner.tell(deathReturn.comeLine());
            return false;
        }
        Optional<Standing> place = arrival.placeNow();
        if (place.isEmpty()) {
            return false;
        }
        if (body == null) {
            stoodWhenUnloaded = null;
            makeBody(place.get());
            return true;
        }
        return moveBody.test(place.get());
    }

    /**
     * The companion is gone: their body, if they have one, is taken out of the world, after {@code beforeTakingOut}.
     */
    public void remove(Consumer<B> beforeTakingOut) {
        if (body != null) {
            beforeTakingOut.accept(body);
            body.takeOutOfTheWorld();
        }
    }

    /**
     * On death it drops what it was doing, and forgets what waited: a dead body neither sleeps, eats nor works.
     * It comes back where {@code home} tries: the adapter's home try (the owner's respawn point or the world's spawn).
     */
    public void letGo(Supplier<Arrival.Attempt> home) {
        changes.lettingGo(body);
        arrival.aimAt(home);
    }

    /**
     * True if the body has gone with its chunk without being killed: no player is near enough to keep that chunk full.
     * What the game then does with the body is each platform's own. On Paper a chunk that drops below full keeps the
     * body, not valid and not ticking, and makes it valid again when it is full again; only a chunk unloaded outright
     * takes the body out of the world, and a body is never saved with the world, so a body found here is still there.
     * On NeoForge the chunk dropping below full saves the body with the chunk and removes it on the same tick, and the
     * saved copy, a new object with the same id, comes back when the chunk is full again. Either way
     * {@link #lostWithItsChunk} takes it out.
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
     * next body; on NeoForge the game has already removed it, so taking it out changes nothing in the game, and keeping
     * its saved copy out when the chunk is full again is the platform adapter's work, not built yet
     * ({@link #wasUnloaded}). Nobody sees it go: a chunk below full is not sent to a player. Its health on this tick is
     * kept for its next body ({@link #makeBody}).
     */
    private void lostWithItsChunk() {
        stoodWhenUnloaded = body.standing();
        Cell stood = stoodWhenUnloaded.at().cell();
        say.accept(String.format(Locale.ROOT, "unloaded with its chunk: waits at %d %d %d until that is loaded again",
                stood.x(), stood.y(), stood.z()));
        changes.leavingWithItsArea(stoodWhenUnloaded, body);
        keptHealth.keep(body.health());
        body.takeOutOfTheWorld();
        body = null;
        arrival.aimWhereItStood(stoodWhenUnloaded);
    }

    /**
     * Each of its ticks, from the tick it finds its body gone with its chunk: once it has been gone 10 seconds without
     * a break, its owner is told once that it is too far away; back sooner, nothing is said for that time away (the
     * owner, 2026-12-07, on when "too far away" is told: only once it has been gone 10 seconds; the loop contract, W3;
     * the counting is {@link TimeAway}'s). A time away ends when a body is back, however that came about: its area
     * loaded again, or {@code /companion come}. It ends with the companion too, when its owner leaves, and nothing is
     * said then.
     */
    private void tellIfTooFarAway() {
        if (timeAway.tick(presence() == Presence.AWAY)) {
            owner.tell(DeathLines.tooFarAwayLine(name));
        }
    }

    /**
     * A new body where it is aimed ({@link Arrival}). False, and no body, while there is no ground there to stand on.
     */
    public boolean spawnBody() {
        Optional<Standing> place = arrival.place();
        if (place.isEmpty()) {
            return false;
        }
        stoodWhenUnloaded = null;
        makeBody(place.get());
        return true;
    }

    /**
     * The one way the companion gets a body: any body it had before is taken out of the world first, so it never has
     * two (the return after death reaches this, while the companion still refers to its dead body).
     *
     * <p>Its health: a body that comes after one that went with its chunk starts at the health that body had on the
     * tick the companion found it gone, never more than the new body's maximum, however it comes: its area loaded
     * again, or {@code /companion come} (the owner, 2026-12-08: a hurt companion stays hurt when its area unloads and
     * loads again). That health is used once, then forgotten. Any other body starts at full health, the body's own
     * greatest: the first body after its owner joins, a fresh companion's, and the return after death, which is at full
     * health and fed, as a respawned player (the owner, 2026-12-08, on the health of a returned body). The health is
     * set before the rest of the companion is told of the new body ({@link BodyChanges#bodyMade}), so a watch on its
     * health does not take it for damage. Its hunger is the companion's and carries over. What is on the body itself
     * and is not its health, absorption and potion effects, is not kept: the next body starts without them.
     */
    private void makeBody(Standing place) {
        if (body != null) {
            body.takeOutOfTheWorld();
        }
        body = maker.make(place);
        body.setHealth(keptHealth.startingHealth(body.greatestHealth()));
        changes.bodyMade(body);
        say.accept("body spawned");
    }
}
