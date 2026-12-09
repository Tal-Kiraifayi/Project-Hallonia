package dev.hallonia.spike.paper;

import dev.hallonia.spike.core.CompanionEvents;
import dev.hallonia.spike.core.Hunger;
import dev.hallonia.spike.core.Presence;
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
    /** Their one body, and the one answer to their presence. */
    private final BodyPresence presence;
    private final NoWayNotice noWay;
    /** Kept for the owner's visit, as this object is, so the 30 minutes of the full-pack lines end with it. */
    private final FullPackNotice fullPack;
    /** Where what their events table escalates goes: the loop they were told of, or none ({@link #tellEscalationsTo}). */
    private LoopCompanions loop = LoopCompanions.NONE;
    private ResolvableProfile skin = Skins.builtIn(Skins.DEFAULT_BUILT_IN);
    private Order order = Order.FOLLOW;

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
        this.presence = new BodyPresence(name, this.owner, hunger, this::say, new BodyChangesHere());
        this.noWay = new NoWayNotice(name, this.owner, this::say);
        this.work = new Workload(name, this.owner, this::say, this::escalated, table);
        this.fullPack = new FullPackNotice(name, this.owner, InstantSource.system());
        pack.giveIronKit();
        pack.giveRations();
        presence.arrive(firstPlace);
    }

    /**
     * Where its body stands now, or where it stood when its chunk was unloaded, even if its own tick has not yet seen
     * it go; null while it is dead or has not appeared. Its owner's leaving keeps this, so that it appears here when
     * they join again.
     */
    Location lastPlace() {
        return presence.lastPlace();
    }

    /** The one answer to what the companion's presence is, from their body's owner ({@link BodyPresence#presence}). */
    Presence presence() {
        return presence.presence();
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
        return presence.steering();
    }

    /**
     * Its food level, saturation and exhaustion. Work that costs a player hunger charges it here, for
     * example {@code hunger().exert(HungerExertion.MINE_BLOCK)} for each block broken.
     */
    Hunger hunger() {
        return hunger;
    }

    boolean hasBody(Mannequin candidate) {
        return presence.hasBody(candidate);
    }

    /** The current body, or null before it has arrived. A new one replaces it each time it returns after dying. */
    Mannequin body() {
        return presence.body();
    }

    /**
     * Follow or hold, obeyed at once: the owner has said what they want now. An errand in hand is set aside on
     * the backlog as it is ({@link Workload}), and nothing waiting is taken up again until the owner says so. Returns
     * what it did to the work in hand, or empty if the triage table did not weigh it; its owner is told nothing here
     * ({@link CompanionOrders} says who is told what).
     */
    Optional<List<Effect>> order(Order newOrder) {
        Optional<List<Effect>> obeyed = work.obey(newOrder.word(), presence.worker());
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
        return work.schedule(newErrand, presence.worker());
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
        return presence.waitsUnloaded();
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
        return work.resume(presence.worker());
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
        presence.body().setProfile(newSkin);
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
        presence.body().swingMainHand();
    }

    /**
     * Puts in its hands and on its body what the pack says. That would end a meal behind the meal's back, and
     * with an empty main-hand slot the meal would be taken for eaten, so a meal is stopped first. With no body (gone
     * with its chunk, or not yet put anywhere) there is nothing to dress: its next body is dressed from the pack.
     */
    void dress() {
        Mannequin body = presence.body();
        if (body == null) {
            return;
        }
        meal.interrupt(body);
        pack.dress(body);
    }

    /**
     * At its owner's word: brought beside them at once, if there is ground there to stand on, as their body's owner says
     * ({@link BodyPresence#comeToOwner}); a body there is moved beside them ({@link #moveTo}). Only a companion brought
     * counts as taken on (loop contract, section 6).
     */
    boolean comeToOwner() {
        return presence.comeToOwner(this::moveTo);
    }

    /** The companion is gone: its owner left, it was made fresh, or the plugin stopped. Its work goes with it. */
    void remove() {
        work.forgetAll(presence.worker());
        presence.remove(sleep::wake);
    }

    /** A blocked hit takes no health, so the shield rule reports it. */
    void noteBlocked(double damage) {
        say(String.format(Locale.ROOT, "blocked %.1f damage with its shield", damage));
    }

    /**
     * One game tick, highest priority first. First its body ({@link BodyPresence#tick}): one gone with its chunk is
     * noticed, and with no body a new one is tried; then its time away is counted; with still no body, nothing more; then
     * waiting to return while dead. Then damage taken and hunger, then a fight if something is after it or its owner,
     * otherwise sleep, its errand or following, and a meal. The pose comes last, from what it ended up doing.
     */
    void tick() {
        if (!presence.tick()) {
            return;
        }
        // Only a new body, or one lost with its chunk, changes these, and neither comes in the rest of this tick.
        Mannequin body = presence.body();
        FollowSteering steering = presence.steering();
        fight.coolDown();
        healthWatch.noteDamageTaken(body);
        tickHunger(body, steering);
        if (body.isDead()) {
            return;
        }
        CubeMobTouch.tick(body);
        if (body.isDead()) {
            // A slime's touch can be the last hit. A dead body does no work; the next tick starts its return.
            return;
        }
        Mob attacker = ownerWithinLeash(body) ? fight.nearestAttacker(body) : null;
        fight.noteOpponent(attacker, body);
        if (attacker != null) {
            work.pause(presence.worker());
            meal.interrupt(body);
            sleep.wake(body);
            fight.engage(body, steering, attacker, order == Order.FOLLOW);
        } else {
            ShieldArm.lower(body);
            restOrFollow(body, steering);
        }
        posture.update(body, attacker != null, steering.isWalking());
    }

    /**
     * Hunger runs before anything moves this tick, so that what the body did since the last tick is charged
     * at the pace it was done. Starvation can kill on hard, which is why the caller looks at the body again.
     */
    private void tickHunger(Mannequin body, FollowSteering steering) {
        hungerUpkeep.tick(body, steering);
        healthWatch.noteHealing(body);
        pack.showHunger(hunger.foodLevel(), hunger.saturation(), body.hasPotionEffect(PotionEffectType.HUNGER));
    }

    /**
     * With nothing to fight: while its owner is in bed and it is following, it goes to sleep too.
     * Otherwise it works on its errand if it has one, or takes up a waiting one, or follows or holds, and eats
     * if it is hungry. On hold it stays at its post, awake.
     */
    private void restOrFollow(Mannequin body, FollowSteering steering) {
        Block ownerBed = owner.location().getBlock();
        if (order == Order.FOLLOW && owner.isSleeping() && ownerWithinLeash(body) && Tag.BEDS.isTagged(ownerBed.getType())) {
            work.pause(presence.worker());
            sleep.tick(body, steering, ownerBed);
            return;
        }
        sleep.wake(body);
        if (!work.hasErrand()) {
            work.idle(presence.worker());
        }
        if (!work.hasErrand()) {
            followOrHold(body, steering);
        } else if (meal.isEating()) {
            // An errand waits while the companion eats: its hands are full.
            work.pause(presence.worker());
            steering.stop();
        } else {
            work.work(presence.worker());
        }
        meal.tick(body);
    }

    /**
     * Following, it walks however far its owner is, goes round what it cannot cross, and says once when it has
     * found no way or cannot keep up. It is never put beside its owner while it follows (owner, 2026-12-05:
     * "Ranger should not be teleporting to me").
     */
    private void followOrHold(Mannequin body, FollowSteering steering) {
        if (order == Order.HOLD) {
            steering.stop();
        } else {
            steering.tick(owner.location());
            noWay.update(steering, body.getLocation());
        }
    }

    /** Brought to a standing place beside its owner; with none, or a body that cannot be moved, it stays. True if moved. */
    private boolean moveTo(Location place) {
        if (place == null || !presence.steering().putAt(place)) {
            return false;
        }
        hungerUpkeep.forgetMovement();
        return true;
    }

    private void say(String event) {
        events.accept(event);
    }

    /** A fight never pulls the companion further from its owner than this; past it, following wins. */
    private boolean ownerWithinLeash(Mannequin body) {
        Location at = owner.location();
        return at.getWorld() == body.getWorld()
                && FollowSteering.horizontalDistance(body.getLocation(), at) <= WorkArea.LEASH;
    }

    /**
     * A bare companion body with this name on its plate, as {@link CompanionBody#spawn} makes it, belonging to no
     * companion: the checks build their own bodies with it. A companion gets its bodies only from their body's owner
     * ({@link BodyPresence}).
     */
    static Mannequin bareBody(String name, Location at, ResolvableProfile skin) {
        return CompanionBody.spawn(name, at, skin);
    }

    /** What a body's coming and going means for the rest of this companion, as their body's owner asks. */
    private final class BodyChangesHere implements BodyPresence.BodyChanges {
        @Override
        public ResolvableProfile skin() {
            return skin;
        }

        @Override
        public void dress(Mannequin body) {
            pack.dress(body);
        }

        @Override
        public Worker bodyMade(Mannequin body, FollowSteering steering) {
            hungerUpkeep.forgetMovement();
            Worker worker = new Worker(name, body, steering, pack, hunger, owner, DemoCompanion.this::say, fullPack);
            fight.forgetOpponent();
            healthWatch.watch(body);
            return worker;
        }

        @Override
        public void leavingWithItsArea(Location stood, FollowSteering steering, Mannequin body) {
            if (order == Order.FOLLOW && !work.hasErrand()) {
                steering.whyOutOfReach(owner.location()).ifPresent(why -> noWay.leftBehind(stood, why));
            }
            meal.interrupt(body);
            work.pause(presence.worker());
        }

        @Override
        public void lettingGo(Mannequin body) {
            sleep.wake(body);
            meal.interrupt(body);
            work.forgetAll(presence.worker());
        }
    }
}
