package dev.hallonia.spike.paper;

import dev.hallonia.spike.core.CompanionEvents;
import dev.hallonia.spike.core.DeathLines;
import dev.hallonia.spike.core.Hunger;
import dev.hallonia.spike.core.KeptHealth;
import dev.hallonia.spike.core.TimeAway;
import dev.hallonia.spike.core.loop.Effect;
import dev.hallonia.spike.core.loop.Escalation;
import io.papermc.paper.datacomponent.item.ResolvableProfile;
import java.time.InstantSource;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.function.Consumer;
import java.util.function.Supplier;
import org.bukkit.Location;
import org.bukkit.Tag;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.block.Block;
import org.bukkit.entity.Mannequin;
import org.bukkit.entity.Mob;
import org.bukkit.entity.Pose;
import org.bukkit.potion.PotionEffectType;

/**
 * One companion for the visual demo: a mannequin that follows its owner, fights back, gets hungry and eats,
 * sleeps when its owner does, and carries a pack. It can be given an {@link Errand}: work it does on its own.
 * The body is never saved with the world; it exists only while this object does. What it does is reported
 * as events, which the demo writes to the server log, so a fight can be checked without a screenshot.
 * It knows its owner only as an {@link Owner}, so the headless checks can run it with a stand-in.
 *
 * <p>Its body is put only on ground it can stand on ({@link Arrival}). Until there is some beside its owner,
 * a new companion has no body at all, and commands to it are answered with the wait.
 */
final class DemoCompanion {
    enum Order {
        FOLLOW, HOLD;

        /** The word the owner gives it by, which the triage table knows it by. */
        String word() {
            return name().toLowerCase(Locale.ROOT);
        }
    }

    /**
     * What the companion's presence is. It is answered in one place, {@link #presence}, and every reader takes that
     * answer rather than working it out from the body (the Epic 0 design, decision 37; the loop contract, section 3, the
     * row {@code refused_unloaded}). Each is one of the snapshot's states (the loop contract, section 2).
     */
    enum Presence {
        /** No body yet: there has been no ground beside their owner to put one on. The snapshot's {@code arriving}. */
        NOT_ARRIVED,
        /** A live body in the world. The snapshot's {@code alive}. */
        HERE,
        /** Dead, in the return. The snapshot's {@code dead}. */
        DEAD,
        /**
         * The body gone with an unloaded area, the tick before the companion's own tick has seen it go included. The
         * snapshot's {@code unloaded}.
         */
        AWAY
    }

    static final String NAME = "Ranger";

    /** The name they were given when they were made, which every line that names them carries. */
    private final String name;
    /** Every part of the companion tells its owner through this, so an order can give the lines it caused. */
    private final RecordingOwner owner;
    private final Consumer<String> events;
    private final CompanionPack pack;
    private final Hunger hunger = new Hunger();
    private final HungerUpkeep hungerUpkeep;
    private final Meal meal;
    private final Sleep sleep = new Sleep(this::say);
    private final Posture posture;
    private final Fight fight;
    private final HealthWatch healthWatch;
    private final Workload work;
    private final Respawn respawn;
    private final Arrival arrival;
    private final NoWayNotice noWay;
    /** Kept for the owner's visit, as this object is, so the 30 minutes of the full-pack lines end with it. */
    private final FullPackNotice fullPack;
    private final TimeAway timeAway = new TimeAway();
    /** Where what their events table escalates goes: the loop they were told of, or none ({@link #tellEscalationsTo}). */
    private LoopCompanions loop = LoopCompanions.NONE;
    private ResolvableProfile skin = Skins.builtIn(Skins.DEFAULT_BUILT_IN);
    private Order order = Order.FOLLOW;
    private Mannequin body;
    private FollowSteering steering;
    private Worker worker;
    /** Where its body stood when its chunk was unloaded with it; null otherwise. */
    private Location stoodWhenUnloaded;
    /** The health its body had when it went with its chunk, for its next body. */
    private final KeptHealth keptHealth = new KeptHealth();

    /** A companion made beside its owner, as {@code /companion fresh} makes one, with the name they are given. */
    DemoCompanion(String name, Owner owner, Consumer<String> events) {
        this(name, owner, events, Arrival::aimBesideOwner, CompanionEvents.TABLE);
    }

    /**
     * For the checks only: a companion made beside their owner whose events table is the one given, so that a check can
     * show the workload acts on whatever its table answers. In play every companion has the core's own table.
     */
    DemoCompanion(String name, Owner owner, Consumer<String> events, CompanionEvents.Table table) {
        this(name, owner, events, Arrival::aimBesideOwner, table);
    }

    /**
     * A companion for an owner who has just joined: it appears where its body last stood when they left, or with
     * no such place (the first join since the server started) at their respawn point or the world's spawn. It
     * is a new companion, with its starting kit; only the place is remembered.
     */
    static DemoCompanion joining(String name, Owner owner, Consumer<String> events, Location lastPlace) {
        return new DemoCompanion(name, owner, events, arrival -> arrival.aimAtLastPlace(lastPlace), CompanionEvents.TABLE);
    }

    private DemoCompanion(String name, Owner owner, Consumer<String> events, Consumer<Arrival> firstPlace,
                          CompanionEvents.Table table) {
        this.name = name;
        this.pack = new CompanionPack(name);
        this.meal = new Meal(pack, hunger, this::say);
        this.owner = new RecordingOwner(owner);
        this.events = events;
        this.hungerUpkeep = new HungerUpkeep(name, hunger, this::say, this.owner::tell);
        this.fight = new Fight(this.owner, hunger, this::say);
        this.healthWatch = new HealthWatch(this::say, hungerUpkeep);
        this.posture = new Posture(this.owner, sleep, this::say);
        this.arrival = new Arrival(name, this.owner, this::say);
        this.noWay = new NoWayNotice(name, this.owner, this::say);
        this.respawn = new Respawn(name, this.owner, hunger, this::say, this::letGo, this::spawnBody);
        this.work = new Workload(name, this.owner, this::say, this::escalated, table);
        this.fullPack = new FullPackNotice(name, this.owner, InstantSource.system());
        pack.giveIronKit();
        pack.giveRations();
        firstPlace.accept(arrival);
        spawnBody();
    }

    /**
     * Where its body stands now, or where it stood when its chunk was unloaded, even if its own tick has not yet seen
     * it go; null while it is dead or has not appeared. Its owner's leaving keeps this, so that it appears here when
     * they join again.
     */
    Location lastPlace() {
        return switch (presence()) {
            case HERE -> body.getLocation();
            case AWAY -> body != null ? body.getLocation() : stoodWhenUnloaded;
            case NOT_ARRIVED, DEAD -> null;
        };
    }

    /**
     * The one answer to what the companion's presence is ({@link Presence}). Away is asked first: a body gone with its area
     * is away even while the companion still refers to it, before their own tick has seen it go; not arrived is then only
     * for a companion that has not yet had a body.
     */
    Presence presence() {
        if (waitsUnloaded()) {
            return Presence.AWAY;
        }
        if (body == null) {
            return Presence.NOT_ARRIVED;
        }
        return body.isDead() ? Presence.DEAD : Presence.HERE;
    }

    /** The name they were given when they were made. */
    String name() {
        return name;
    }

    Order order() {
        return order;
    }

    CompanionPack pack() {
        return pack;
    }

    /** The current body's steering, or null before it has arrived. The checks read what it is doing. */
    FollowSteering steering() {
        return steering;
    }

    /**
     * Its food level, saturation and exhaustion. Work that costs a player hunger charges it here, for
     * example {@code hunger().exert(HungerExertion.MINE_BLOCK)} for each block broken.
     */
    Hunger hunger() {
        return hunger;
    }

    boolean hasBody(Mannequin candidate) {
        return candidate.equals(body);
    }

    /** The current body, or null before it has arrived. A new one replaces it each time it returns after dying. */
    Mannequin body() {
        return body;
    }

    /**
     * Follow or hold, obeyed at once: the owner has said what they want now. An errand in hand is set aside on
     * the backlog as it is ({@link Workload}), and nothing waiting is taken up again until the owner says so. Returns
     * what it did to the work in hand, or empty if the triage table did not weigh it; its owner is told nothing here
     * ({@link CompanionOrders} says who is told what).
     */
    Optional<List<Effect>> order(Order newOrder) {
        Optional<List<Effect>> obeyed = work.obey(newOrder.word(), worker);
        if (obeyed.isPresent()) {
            order = newOrder;
        }
        return obeyed;
    }

    /**
     * Gives the companion work to do on its own, weighed against the job in hand ({@link Workload}). False if
     * it did not take the errand on; its owner has been told why.
     */
    boolean start(Errand newErrand) {
        Optional<WorkOutcome> weighed = weigh(newErrand);
        if (weighed.isEmpty()) {
            // The fallback for an order the tables cannot weigh: this entry point hands it on as E-06 row 14, since the
            // triage table's answer is not an events-table decision. The route says who is asked, the owner or an AI.
            escalated(CompanionEvents.Decision.NO_ROW, new Escalation.Raised.TypedOrder(newErrand.orderWord()));
        }
        return weighed.map(WorkOutcome::carriedOut).orElse(false);
    }

    /**
     * The loop they are driven by from now on: what their events table escalates goes there
     * ({@link LoopCompanions#escalated}). Until a loop is told of them, it goes where it goes with no loop.
     */
    void tellEscalationsTo(LoopCompanions driving) {
        loop = driving;
    }

    /** What their events table escalated, with the table's answer as it gave it, handed to the one route. */
    void escalated(CompanionEvents.Decision decision, Escalation.Raised raised) {
        loop.escalated(this, decision, raised);
    }

    /** E-06 row 13's interval has run out: the table is asked about the time passed ({@link Workload#timePassed}). */
    void timePassed() {
        work.timePassed();
    }

    /**
     * As {@link #start}, with what came of it in the loop contract's words (section 3): started, started after the unit
     * in hand, or refused with the backlog full, and what it did to the work in hand. Empty if the triage table did not
     * weigh it; its owner is told nothing here ({@link CompanionOrders} says who is told what).
     */
    Optional<WorkOutcome> weigh(Errand newErrand) {
        return work.schedule(newErrand, worker);
    }

    boolean isOnErrand() {
        return work.hasErrand();
    }

    /** The errand in hand, if any; the loop's snapshot reads it. */
    Optional<Errand> errandInHand() {
        return work.inHand();
    }

    /** The errands set aside on its backlog, oldest first; the loop's snapshot reads them. */
    List<WaitingJob> waitingJobList() {
        return work.waiting();
    }

    /** The mob it is fighting now, or null; the loop's snapshot reads it. */
    Mob opponent() {
        return fight.opponent();
    }

    /** True while its body has gone with an unloaded chunk and waits for that chunk, even before its own tick has seen it. */
    boolean waitsUnloaded() {
        return body == null ? stoodWhenUnloaded != null : wasUnloaded(body);
    }

    /** How many errands wait on its backlog. */
    int waitingJobs() {
        return work.waitingJobs();
    }

    /** {@code /companion backlog}. */
    void tellBacklog() {
        work.tellBacklog();
    }

    /** {@code /companion resume}, with what came of it in the loop contract's words (section 3). */
    WorkOutcome resume() {
        return work.resume(worker);
    }

    /** A chat line for its owner that no part of it says on its own: an order's line, or the loop's. */
    void tellOwner(String line) {
        owner.tell(line);
    }

    /** Runs the work, and gives the lines its owner was told meanwhile, in the order sent. */
    <T> RecordingOwner.Recorded<T> recordingWhatTheOwnerIsTold(Supplier<T> work) {
        return owner.recording(work);
    }

    /** {@code /companion drop}. True if at least one waiting job was forgotten. */
    boolean dropBacklog() {
        return work.drop();
    }

    void skin(ResolvableProfile newSkin) {
        skin = newSkin;
        body.setProfile(newSkin);
    }

    /** A pose asked for by command lasts only while the companion stands idle; see {@link Posture}. */
    void pose(Pose pose) {
        posture.ask(pose);
    }

    /**
     * @platform.paper arm-swing: swingMainHand(). Seen in a client.
     * @platform.neoforge arm-swing: swing(InteractionHand.MAIN_HAND). Tested server side on 26.1.2.
     */
    void swing() {
        body.swingMainHand();
    }

    /**
     * Puts in its hands and on its body what the pack says. That would end a meal behind the meal's back, and
     * with an empty main-hand slot the meal would be taken for eaten, so a meal is stopped first. With no body (gone
     * with its chunk, or not yet put anywhere) there is nothing to dress: its next body is dressed from the pack.
     */
    void dress() {
        if (body == null) {
            return;
        }
        meal.interrupt(body);
        pack.dress(body);
    }

    /**
     * At its owner's word: brought beside them at once, if there is ground there to stand on. The one way, with
     * {@code /companion fresh}, that it is put beside them (owner, 2026-12-05: "Only on /companion come"). With
     * no body, its last one unloaded with a chunk far off, a body is made beside them; a body gone with its chunk that its
     * own tick has not yet seen is taken for gone first, as its tick would, and never for dead. True if it was brought;
     * false, and nothing done, with no ground there, or while it is dead, in its return: then its owner is told that it is
     * dead and when it comes back, or what holds it ({@link Respawn#comeLine}). It counts as dead when its return is
     * underway, or, in the tick it is killed, before its first tick dead, when its body is still in the world and dead.
     * Only a companion brought counts as taken on (loop contract, section 6).
     */
    boolean comeToOwner() {
        if (body != null && wasUnloaded(body)) {
            lostWithItsChunk();
        }
        if (respawn.isUnderway() || body != null && body.isDead()) {
            owner.tell(respawn.comeLine());
            return false;
        }
        Location place = arrival.placeNow();
        if (place == null) {
            return false;
        }
        if (body == null) {
            stoodWhenUnloaded = null;
            makeBody(place);
            return true;
        }
        return moveTo(place);
    }

    /** The companion is gone: its owner left, it was made fresh, or the plugin stopped. Its work goes with it. */
    void remove() {
        work.forgetAll(worker);
        if (body != null) {
            sleep.wake(body);
            takeOutOfTheWorld(body);
        }
    }

    /** A blocked hit takes no health, so the shield rule reports it. */
    void noteBlocked(double damage) {
        say(String.format(Locale.ROOT, "blocked %.1f damage with its shield", damage));
    }

    /**
     * One game tick, highest priority first. First its body: one gone with its chunk is noticed, and with no body a new
     * one is tried; then its time away is counted from what is true after that, so the tick a body is made counts as back
     * ({@link #tellIfTooFarAway}); with still no body, nothing more. Then waiting to return while dead, then damage taken
     * and hunger, then a fight if something is after it or its owner, otherwise sleep, its errand or following, and a
     * meal. The pose comes last, from what it ended up doing.
     */
    void tick() {
        if (body != null && wasUnloaded(body)) {
            lostWithItsChunk();
        }
        if (body == null) {
            spawnBody();
        }
        tellIfTooFarAway();
        if (body == null) {
            return;
        }
        if (body.isDead()) {
            respawn.tick();
            return;
        }
        fight.coolDown();
        healthWatch.noteDamageTaken(body);
        tickHunger();
        if (body.isDead()) {
            return;
        }
        CubeMobTouch.tick(body);
        if (body.isDead()) {
            // A slime's touch can be the last hit. A dead body does no work; the next tick starts its return.
            return;
        }
        Mob attacker = ownerWithinLeash() ? fight.nearestAttacker(body) : null;
        fight.noteOpponent(attacker, body);
        if (attacker != null) {
            work.pause(worker);
            meal.interrupt(body);
            sleep.wake(body);
            fight.engage(body, steering, attacker, order == Order.FOLLOW);
        } else {
            ShieldArm.lower(body);
            restOrFollow();
        }
        posture.update(body, attacker != null, steering.isWalking());
    }

    /**
     * Hunger runs before anything moves this tick, so that what the body did since the last tick is charged
     * at the pace it was done. Starvation can kill on hard, which is why the caller looks at the body again.
     */
    private void tickHunger() {
        hungerUpkeep.tick(body, steering);
        healthWatch.noteHealing(body);
        pack.showHunger(hunger.foodLevel(), hunger.saturation(), body.hasPotionEffect(PotionEffectType.HUNGER));
    }

    /**
     * With nothing to fight: while its owner is in bed and it is following, it goes to sleep too.
     * Otherwise it works on its errand if it has one, or takes up a waiting one, or follows or holds, and eats
     * if it is hungry. On hold it stays at its post, awake.
     */
    private void restOrFollow() {
        Block ownerBed = owner.location().getBlock();
        if (order == Order.FOLLOW && owner.isSleeping() && ownerWithinLeash() && Tag.BEDS.isTagged(ownerBed.getType())) {
            work.pause(worker);
            sleep.tick(body, steering, ownerBed);
            return;
        }
        sleep.wake(body);
        if (!work.hasErrand()) {
            work.idle(worker);
        }
        if (!work.hasErrand()) {
            followOrHold();
        } else if (meal.isEating()) {
            // An errand waits while the companion eats: its hands are full.
            work.pause(worker);
            steering.stop();
        } else {
            work.work(worker);
        }
        meal.tick(body);
    }

    /**
     * Following, it walks however far its owner is, goes round what it cannot cross, and says once when it has
     * found no way or cannot keep up. It is never put beside its owner while it follows (owner, 2026-12-05:
     * "Ranger should not be teleporting to me").
     */
    private void followOrHold() {
        if (order == Order.HOLD) {
            steering.stop();
        } else {
            steering.tick(owner.location());
            noWay.update(steering, body.getLocation());
        }
    }

    /** Brought to a standing place beside its owner; with none, or a body that cannot be moved, it stays. True if moved. */
    private boolean moveTo(Location place) {
        if (place == null || !steering.putAt(place)) {
            return false;
        }
        hungerUpkeep.forgetMovement();
        return true;
    }

    private void say(String event) {
        events.accept(event);
    }

    /** A fight never pulls the companion further from its owner than this; past it, following wins. */
    private boolean ownerWithinLeash() {
        Location at = owner.location();
        return at.getWorld() == body.getWorld()
                && FollowSteering.horizontalDistance(body.getLocation(), at) <= WorkArea.LEASH;
    }

    /**
     * On death it drops what it was doing, and forgets what waited: a dead body neither sleeps, eats nor works.
     * It comes back at its owner's respawn point, or the world's spawn.
     */
    private void letGo() {
        sleep.wake(body);
        meal.interrupt(body);
        work.forgetAll(worker);
        arrival.aimHome();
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
     * waits: its steering may have had no tick to say so, and no body comes to say it while the chunk stays unloaded.
     * That it is too far away is told later, if at all ({@link #tellIfTooFarAway}). Nothing is said when it reappears.
     * The body is taken out of the world before it is let go: left in a chunk kept below full, it would be valid again
     * when that chunk is full, beside the next body ({@link #wasUnloaded}). Nobody sees it go: a chunk below full is not
     * sent to a player. Its health on this tick is kept for its next body ({@link #makeBody}).
     */
    private void lostWithItsChunk() {
        stoodWhenUnloaded = body.getLocation();
        say(String.format(Locale.ROOT, "unloaded with its chunk: waits at %d %d %d until that is loaded again",
                stoodWhenUnloaded.getBlockX(), stoodWhenUnloaded.getBlockY(), stoodWhenUnloaded.getBlockZ()));
        if (order == Order.FOLLOW && !work.hasErrand()) {
            steering.whyOutOfReach(owner.location()).ifPresent(why -> noWay.leftBehind(stoodWhenUnloaded, why));
        }
        meal.interrupt(body);
        work.pause(worker);
        keptHealth.keep(body.getHealth());
        takeOutOfTheWorld(body);
        body = null;
        arrival.aimWhereItStood(stoodWhenUnloaded);
    }

    /**
     * Each of its ticks, from the tick it finds its body gone with its chunk: once it has been gone 10 seconds without a
     * break, its owner is told once that it is too far away; back sooner, nothing is said for that time away (the owner,
     * 2026-12-07: told only once it has been gone 10 seconds; the loop contract, W3; the counting is {@link TimeAway}'s).
     * A time away ends when a body is back, however that came about: its area loaded again, or {@code /companion come}.
     * It ends with the companion too, when its owner leaves, and nothing is said then.
     */
    private void tellIfTooFarAway() {
        if (timeAway.tick(presence() == Presence.AWAY)) {
            owner.tell(tooFarAwayLine(name));
        }
    }

    /**
     * The owner's part {@code tooFarAway}, filled by its own method: told once after 10 seconds away
     * ({@link #tellIfTooFarAway}), and as the answer to a typed word each time it is typed while the body is away (the
     * Epic 0 design, decisions 30, 33 and 37; the loop contract, W3 and section 3, the row {@code refused_unloaded}).
     */
    static String tooFarAwayLine(String name) {
        return DeathLines.tooFarAway.fill(DeathLines.Values.of(name));
    }

    /** A new body where it is aimed ({@link Arrival}). False, and no body, while there is no ground there to stand on. */
    private boolean spawnBody() {
        Location place = arrival.place();
        if (place == null) {
            return false;
        }
        stoodWhenUnloaded = null;
        makeBody(place);
        return true;
    }

    /**
     * The one way the companion gets a body: any body it had before is taken out of the world first, so it never has two
     * (the return after death reaches this, while the companion still refers to its dead body).
     *
     * <p>Its health: a body that comes after one that went with its chunk starts at the health that body had on the tick
     * the companion found it gone, never more than the new body's maximum, however it comes: its area loaded again, or
     * {@code /companion come} (the owner, 2026-12-08: a hurt companion stays hurt when its area unloads and loads again).
     * That health is used once, then forgotten. Any other body starts at full health, the mannequin's own 20: the first
     * body after its owner joins, a fresh companion's, and the return after death, which is at full health and fed, as a
     * respawned player (the owner, 2026-12-08). The health is set before the health watch is pointed at the new body,
     * so it is not taken for damage: nothing "took" is logged and no hunger is charged for it. Its hunger is the
     * companion's and carries over. What is on the body itself and is not its health, absorption and potion effects, is
     * not kept: the next body starts without them.
     */
    private void makeBody(Location place) {
        if (body != null) {
            takeOutOfTheWorld(body);
        }
        body = CompanionBody.spawn(name, place, skin);
        body.setHealth(keptHealth.startingHealth(maxHealth(body)));
        pack.dress(body);
        steering = new FollowSteering(body, hunger::canSprint);
        hungerUpkeep.forgetMovement();
        worker = new Worker(name, body, steering, pack, hunger, owner, this::say, fullPack);
        fight.forgetOpponent();
        healthWatch.watch(body);
        say("body spawned");
    }

    /**
     * Takes a body out of the world, wherever it is: in a full chunk, or in one below full where it is not valid. A body
     * the game has already taken out stays as it was, as a removal keeps its first reason.
     *
     * @platform.paper body-removal: Entity#remove discards the body (Entity#discard, reason DISCARDED), in a chunk below
     *     full too; Entity#setRemoved keeps the first removal reason. Tested headless.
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

    /**
     * A bare companion body with this name on its plate, as {@link CompanionBody#spawn} makes it, belonging to no
     * companion: the checks build their own bodies with it. A companion gets its bodies only through {@link #makeBody}.
     */
    static Mannequin bareBody(String name, Location at, ResolvableProfile skin) {
        return CompanionBody.spawn(name, at, skin);
    }
}
