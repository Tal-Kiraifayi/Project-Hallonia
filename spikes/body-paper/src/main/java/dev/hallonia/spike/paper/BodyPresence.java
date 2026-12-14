package dev.hallonia.spike.paper;

import dev.hallonia.spike.core.Arrival;
import dev.hallonia.spike.core.DeathLines;
import dev.hallonia.spike.core.Ground;
import dev.hallonia.spike.core.Hunger;
import dev.hallonia.spike.core.KeptHealth;
import dev.hallonia.spike.core.Presence;
import dev.hallonia.spike.core.TimeAway;
import java.util.Locale;
import java.util.function.Consumer;
import java.util.function.Predicate;
import org.bukkit.Location;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.entity.Mannequin;

/**
 * A companion's one body: making it, losing it with its area, letting it go when the companion dies, and taking it
 * out, with where the body stood when its area unloaded, the health the body had then, and the count of the companion's
 * time away. This class holds the handle to the body and the place kept from an unload, and nothing else stands for the
 * companion's presence: their presence is worked out here, each time it is asked, from what this class holds
 * ({@link Presence#answer}), because the game changes their presence in two ways they do not see until their own tick
 * (the area unloads; the body is killed).
 *
 * <p>Each new body is made with the companion's skin and dressed from their pack ({@link Appearance}). What a body's
 * coming and going means for the rest of the companion is passed in ({@link BodyChanges}); this class knows nothing
 * else of them. The steering and the worker are made with each body: both are null until the first body, and stay the
 * last ones while the body is away.
 */
final class BodyPresence {
    /** What a body's coming and going means for the rest of the companion, in the order this class asks. */
    interface BodyChanges {
        /**
         * A new body is made, with its steering: what was the last body's is forgotten, and the new one is watched.
         * Gives the worker the companion's errands use with this body.
         */
        Worker bodyMade(Mannequin body, FollowSteering steering);

        /** The body is going with its area, before it is taken out: what it was doing stops, as at {@code stood}. */
        void leavingWithItsArea(Location stood, FollowSteering steering, Mannequin body);

        /**
         * On the companion's first tick dead, before their next body is aimed at home: what the body was doing is
         * dropped.
         */
        void lettingGo(Mannequin body);
    }

    /** The name of the companion whose body it is, which every body and every line it tells carries. */
    private final String name;
    /** The server's loaded worlds, where every place for a body is looked for. */
    private static final Ground GROUND = new WorldGround();
    private final Owner owner;
    private final Hunger hunger;
    private final Consumer<String> say;
    /** How each new body looks, as the last one did. */
    private final Appearance appearance;
    private final BodyChanges changes;
    private final Arrival arrival;
    private final Respawn respawn;
    private final TimeAway timeAway = new TimeAway();
    /** The health its body had when it went with its chunk, for its next body. */
    private final KeptHealth keptHealth = new KeptHealth();
    private Mannequin body;
    private FollowSteering steering;
    private Worker worker;
    /** Where its body stood when its chunk was unloaded with it; null otherwise. */
    private Location stoodWhenUnloaded;

    BodyPresence(String name, Owner owner, Hunger hunger, Consumer<String> say, Appearance appearance,
                 BodyChanges changes) {
        this.name = name;
        this.owner = owner;
        this.hunger = hunger;
        this.say = say;
        this.appearance = appearance;
        this.changes = changes;
        this.arrival = new Arrival(name, owner, GROUND, say);
        this.respawn = new Respawn(name, owner, hunger, say, this::letGo, this::spawnBody);
    }

    /** The first body, aimed where {@code firstPlace} says; none yet while there is no ground there to stand on. */
    void arrive(Consumer<Arrival> firstPlace) {
        firstPlace.accept(arrival);
        spawnBody();
    }

    /**
     * Where its body stands now, or where it stood when its chunk was unloaded, even if its own tick has not yet seen
     * it go; null while it is dead or has not appeared. Their owner's leaving keeps this, for the join rule to weigh
     * when the owner joins again (the Epic 0 design, decision 38).
     */
    Location lastPlace() {
        return switch (presence()) {
            case HERE -> body.getLocation();
            case AWAY -> body != null ? body.getLocation() : stoodWhenUnloaded;
            case NOT_ARRIVED, DEAD -> null;
        };
    }

    /**
     * The one answer to what the companion's presence is ({@link Presence#answer}), from the four facts this holds.
     * Away is asked first: a body gone with its area is away even while the companion still refers to it, before their
     * own tick has seen it go; not arrived is then only for a companion that has not yet had a body. A body removed
     * with health above 0 is dead to the game but away to this answer.
     */
    Presence presence() {
        boolean hasBody = body != null;
        return Presence.answer(hasBody, hasBody && wasUnloaded(body), hasBody && body.isDead(),
                stoodWhenUnloaded != null);
    }

    /**
     * True while its body has gone with an unloaded chunk and waits for that chunk, even before its own tick has seen
     * it.
     */
    boolean waitsUnloaded() {
        return presence() == Presence.AWAY;
    }

    /** The current body, or null before it has arrived. A new one replaces it each time it returns after dying. */
    Mannequin body() {
        return body;
    }

    /** The current body's steering, or null before it has arrived. */
    FollowSteering steering() {
        return steering;
    }

    /** What the current body's errands work with, or null before it has arrived. */
    Worker worker() {
        return worker;
    }

    boolean hasBody(Mannequin candidate) {
        return candidate.equals(body);
    }

    /**
     * The body's part of one game tick: one gone with its chunk is noticed, and with no body a new one is tried; then
     * the time away is counted from what is true after that, so the tick a body is made counts as back
     * ({@link #tellIfTooFarAway}); then waiting to return while dead. True if there is a live body for the rest of the
     * tick; false with no body, or a dead one.
     */
    boolean tick() {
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
            respawn.tick();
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
     * and when they come back, or what holds them ({@link Respawn#comeLine}). They count as dead when their return is
     * underway, or, in the tick they are killed, before their first tick dead, when their body is still in the world
     * and dead.
     */
    boolean comeToOwner(Predicate<Location> moveBody) {
        if (body != null && wasUnloaded(body)) {
            lostWithItsChunk();
        }
        if (respawn.isUnderway() || body != null && body.isDead()) {
            owner.tell(respawn.comeLine());
            return false;
        }
        Location place = arrival.placeNow().map(Locations::location).orElse(null);
        if (place == null) {
            return false;
        }
        if (body == null) {
            stoodWhenUnloaded = null;
            makeBody(place);
            return true;
        }
        return moveBody.test(place);
    }

    /**
     * The companion is gone: their body, if they have one, is taken out of the world, after {@code beforeTakingOut}.
     */
    void remove(Consumer<Mannequin> beforeTakingOut) {
        if (body != null) {
            beforeTakingOut.accept(body);
            takeOutOfTheWorld(body);
        }
    }

    /**
     * On death it drops what it was doing, and forgets what waited: a dead body neither sleeps, eats nor works.
     * It comes back at its owner's respawn point, or the world's spawn.
     */
    private void letGo() {
        changes.lettingGo(body);
        arrival.aimAt(HomeArrival.tries(name, owner, GROUND));
    }

    /**
     * True if the body has gone with its chunk without being killed: no player is near enough to keep that chunk full.
     * A chunk that drops below full keeps the body in the world, not valid and not ticking, and makes it valid again
     * when it is full again; only a chunk unloaded outright takes the body out of the world, and a body is never saved
     * with the world. So a body found here is still in the world, and {@link #lostWithItsChunk} takes it out.
     *
     * @platform.paper unloaded-body: Entity#isValid is false and its health above 0 once its chunk drops below full
     *     (Moonrise EntityLookup#entityStatusChange calls ServerLevel.EntityCallbacks#onTrackingEnd, which clears
     *     Entity.valid); the body stays in the chunk's ChunkEntitySlices until the chunk is unloaded outright, and
     *     onTrackingStart makes it valid again if the chunk is full first. Tested headless with a real unload by chunk
     *     ticket, the chunk left below full and the chunk unloaded outright, and with Entity#remove.
     * @platform.neoforge unloaded-body: Below full, PersistentEntitySectionManager#updateChunkStatus stops tracking the
     *     body (ServerLevel#getEntity(UUID) no longer finds it) and keeps it in its section; only a chunk unloaded
     *     outright removes it, with getRemovalReason() UNLOADED_TO_CHUNK. Read in the 26.1.2 source. Not built.
     */
    private static boolean wasUnloaded(Mannequin body) {
        return !body.isValid() && body.getHealth() > 0.0;
    }

    /**
     * It has not gone anywhere: it is not dead, and its next body goes where this one stood, once that is loaded again.
     * If it was following an owner now out of its reach, its owner is told once that it cannot keep up, and where it
     * waits: its steering may have had no tick to say so, and no body comes to say it while the chunk stays unloaded
     * ({@link BodyChanges#leavingWithItsArea}). That it is too far away is told later, if at all
     * ({@link #tellIfTooFarAway}). Nothing is said when it reappears. The body is taken out of the world before it is
     * let go: left in a chunk kept below full, it would be valid again when that chunk is full, beside the next body
     * ({@link #wasUnloaded}). Nobody sees it go: a chunk below full is not sent to a player. Its health on this tick is
     * kept for its next body ({@link #makeBody}).
     */
    private void lostWithItsChunk() {
        stoodWhenUnloaded = body.getLocation();
        say.accept(String.format(Locale.ROOT, "unloaded with its chunk: waits at %d %d %d until that is loaded again",
                stoodWhenUnloaded.getBlockX(), stoodWhenUnloaded.getBlockY(), stoodWhenUnloaded.getBlockZ()));
        changes.leavingWithItsArea(stoodWhenUnloaded, steering, body);
        keptHealth.keep(body.getHealth());
        takeOutOfTheWorld(body);
        body = null;
        arrival.aimWhereItStood(Locations.standing(stoodWhenUnloaded));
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
    private boolean spawnBody() {
        Location place = arrival.place().map(Locations::location).orElse(null);
        if (place == null) {
            return false;
        }
        stoodWhenUnloaded = null;
        makeBody(place);
        return true;
    }

    /**
     * The one way the companion gets a body: any body it had before is taken out of the world first, so it never has
     * two (the return after death reaches this, while the companion still refers to its dead body).
     *
     * <p>Its health: a body that comes after one that went with its chunk starts at the health that body had on the
     * tick the companion found it gone, never more than the new body's maximum, however it comes: its area loaded
     * again, or {@code /companion come} (the owner, 2026-12-08: a hurt companion stays hurt when its area unloads and
     * loads again). That health is used once, then forgotten. Any other body starts at full health, the mannequin's own
     * 20: the first body after its owner joins, a fresh companion's, and the return after death, which is at full
     * health and fed, as a respawned player (the owner, 2026-12-08, on the health of a returned body). The health is
     * set before the health watch is pointed at the new body ({@link BodyChanges#bodyMade}), so it is not taken for
     * damage: nothing "took" is logged and no hunger is charged for it. Its hunger is the companion's and carries over.
     * What is on the body itself and is not its health, absorption and potion effects, is not kept: the next body
     * starts without them.
     */
    private void makeBody(Location place) {
        if (body != null) {
            takeOutOfTheWorld(body);
        }
        body = CompanionBody.spawn(name, place, appearance.skin());
        body.setHealth(keptHealth.startingHealth(maxHealth(body)));
        appearance.dress(body);
        steering = new FollowSteering(body, hunger::canSprint);
        worker = changes.bodyMade(body, steering);
        say.accept("body spawned");
    }

    /**
     * Takes a body out of the world, wherever it is: in a full chunk, or in one below full where it is not valid. A
     * body the game has already taken out stays as it was, as a removal keeps its first reason.
     *
     * @platform.paper body-removal: Entity#remove discards the body (Entity#discard, reason DISCARDED), in a chunk
     *     below full too; Entity#setRemoved keeps the first removal reason. Tested headless.
     * @platform.neoforge body-removal: Entity.discard() does the same in the 26.1.2 source. Not built.
     */
    private static void takeOutOfTheWorld(Mannequin body) {
        body.remove();
    }

    /**
     * The most health a body can have.
     *
     * @platform.paper body-health: Attribute.MAX_HEALTH's value, 20 for a mannequin, read with getAttribute; the health
     *     itself is set with LivingEntity#setHealth, which fires no damage or regain event. Tested headless.
     * @platform.neoforge body-health: getMaxHealth() and setHealth(float) on the LivingEntity. Not built.
     */
    private static double maxHealth(Mannequin body) {
        AttributeInstance max = body.getAttribute(Attribute.MAX_HEALTH);
        return max == null ? body.getHealth() : max.getValue();
    }
}
