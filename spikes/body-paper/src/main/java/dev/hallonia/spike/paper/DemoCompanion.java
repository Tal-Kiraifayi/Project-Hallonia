package dev.hallonia.spike.paper;

import dev.hallonia.spike.core.Hunger;
import dev.hallonia.spike.core.HungerExertion;
import dev.hallonia.spike.core.HungerRules;
import io.papermc.paper.datacomponent.item.ResolvableProfile;
import java.util.Comparator;
import java.util.Locale;
import java.util.Objects;
import java.util.function.Consumer;
import net.kyori.adventure.text.Component;
import org.bukkit.Location;
import org.bukkit.Tag;
import org.bukkit.attribute.Attribute;
import org.bukkit.block.Block;
import org.bukkit.damage.DamageSource;
import org.bukkit.damage.DamageType;
import org.bukkit.entity.Enemy;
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
 */
final class DemoCompanion {
    enum Order { FOLLOW, HOLD }

    static final String NAME = "Ranger";
    private static final double STRIKE_REACH = 3.0;
    private static final double NOTICE_RANGE = 10.0;
    private static final double MELEE_DISTANCE = 1.5;
    private static final double LEASH = 16.0;
    private static final int TICKS_BETWEEN_STRIKES = 12;
    private static final int RESPAWN_TICKS = 100;
    private static final double RETURN_CLEARANCE = 10.0;
    private static final double SPAWN_DISTANCE = 2.0;

    private final Owner owner;
    private final Consumer<String> events;
    private final CompanionPack pack = new CompanionPack(NAME);
    private final Hunger hunger = new Hunger();
    private final HungerUpkeep hungerUpkeep;
    private final Meal meal = new Meal(pack, hunger, this::say);
    private final Sleep sleep = new Sleep(this::say);
    private ResolvableProfile skin = Skins.builtIn(Skins.DEFAULT_BUILT_IN);
    private Order order = Order.FOLLOW;
    private Errand errand;
    private Mannequin body;
    private FollowSteering steering;
    private Worker worker;
    private Mob opponent;
    private Pose askedPose;
    private double lastHealth;
    private int strikeCooldown;
    private int respawnCountdown;
    private boolean returnDelayed;

    DemoCompanion(Owner owner, Consumer<String> events) {
        this.owner = owner;
        this.events = events;
        this.hungerUpkeep = new HungerUpkeep(hunger, this::say, owner::tell);
        pack.giveIronKit();
        pack.giveRations();
        spawnBody();
    }

    CompanionPack pack() {
        return pack;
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

    /** The current body. A new one replaces it each time the companion returns after dying. */
    Mannequin body() {
        return body;
    }

    /** A new order ends any errand: the owner has said what they want instead. */
    void order(Order newOrder) {
        endErrandEarly();
        order = newOrder;
    }

    /** Gives the companion work to do on its own. It replaces any errand already running. */
    void start(Errand newErrand) {
        endErrandEarly();
        errand = newErrand;
        say("errand started: " + newErrand.name());
    }

    boolean isOnErrand() {
        return errand != null;
    }

    void skin(ResolvableProfile newSkin) {
        skin = newSkin;
        body.setProfile(newSkin);
    }

    /** A pose asked for by command lasts only while the companion stands idle; see {@link #updatePose}. */
    void pose(Pose pose) {
        askedPose = pose;
    }

    /**
     * @platform.paper arm-swing: swingMainHand(). Seen in a client.
     * @platform.neoforge arm-swing: swing(InteractionHand.MAIN_HAND). Tested server side on 26.1.2.
     */
    void swing() {
        body.swingMainHand();
    }

    void dress() {
        pack.dress(body);
    }

    void comeToOwner() {
        body.teleport(besideOwner());
        hungerUpkeep.forgetMovement();
    }

    void remove() {
        sleep.wake(body);
        body.remove();
    }

    void tick() {
        if (body.isDead()) {
            waitThenRespawn();
            return;
        }
        strikeCooldown = Math.max(0, strikeCooldown - 1);
        noteDamageTaken();
        tickHunger();
        if (body.isDead()) {
            return;
        }
        CubeMobTouch.tick(body);
        Mob attacker = ownerWithinLeash() ? nearestAttacker() : null;
        noteOpponent(attacker);
        if (attacker != null) {
            pauseErrand();
            meal.interrupt(body);
            sleep.wake(body);
            engage(attacker);
        } else {
            ShieldArm.lower(body);
            restOrFollow();
        }
        updatePose(attacker != null);
    }

    /**
     * Hunger runs before anything moves this tick, so that what the body did since the last tick is charged
     * at the pace it was done. Starvation can kill on hard, which is why the caller looks at the body again.
     */
    private void tickHunger() {
        hungerUpkeep.tick(body, steering);
        // Healing is not damage: without this, a heal followed by a smaller hit would go unnoticed next tick.
        lastHealth = Math.max(lastHealth, body.getHealth());
        pack.showHunger(hunger.foodLevel(), hunger.saturation(), body.hasPotionEffect(PotionEffectType.HUNGER));
    }

    /**
     * With nothing to fight: while its owner is in bed and it is following, it goes to sleep too.
     * Otherwise it works on its errand if it has one, or follows or holds, and eats if it is hungry. On hold
     * it stays at its post, awake.
     */
    private void restOrFollow() {
        Block ownerBed = owner.location().getBlock();
        if (order == Order.FOLLOW && owner.isSleeping() && ownerWithinLeash() && Tag.BEDS.isTagged(ownerBed.getType())) {
            pauseErrand();
            sleep.tick(body, steering, ownerBed);
            return;
        }
        sleep.wake(body);
        if (errand == null) {
            followOrHold();
        } else {
            workOrPauseToEat();
        }
        meal.tick(body);
    }

    /** An errand waits while the companion eats: its hands are full. */
    private void workOrPauseToEat() {
        if (meal.isEating()) {
            pauseErrand();
            steering.stop();
        } else if (!errand.tick(worker)) {
            say("errand finished: " + errand.name());
            errand = null;
        }
    }

    private void pauseErrand() {
        if (errand != null) {
            errand.pause(worker);
        }
    }

    private void endErrandEarly() {
        if (errand == null) {
            return;
        }
        errand.pause(worker);
        say("errand ended early: " + errand.name());
        errand = null;
    }

    private void followOrHold() {
        if (order == Order.HOLD) {
            steering.stop();
        } else if (!steering.tick(owner.location())) {
            comeToOwner();
        }
    }

    /**
     * The pose follows from what the companion is doing, so nobody has to set it: upright in a fight,
     * lying down while asleep, crouched while its owner sneaks, upright otherwise. A pose asked for by
     * command is dropped as soon as the companion has to walk or fight.
     *
     * @platform.paper pose: setPose(Pose), limited to Mannequin.validPoses(). Seen in a client for two poses.
     * @platform.neoforge pose: The game's setPose. Tested server side for the sleeping pose on 26.1.2.
     */
    private void updatePose(boolean fighting) {
        if (fighting || steering.isWalking()) {
            askedPose = null;
        }
        Pose wanted = poseFor(fighting);
        if (body.getPose() != wanted) {
            body.setPose(wanted);
            say("pose " + wanted.name().toLowerCase(Locale.ROOT));
        }
    }

    private Pose poseFor(boolean fighting) {
        if (fighting) {
            return Pose.STANDING;
        }
        if (sleep.isAsleep()) {
            return Pose.SLEEPING;
        }
        if (askedPose != null) {
            return askedPose;
        }
        return owner.isSneaking() ? Pose.SNEAKING : Pose.STANDING;
    }

    /**
     * While something is after the companion or its owner, the attacker has its attention, not the owner:
     * it closes in (unless told to hold), keeps facing the attacker, and strikes when in reach. Its shield
     * is up the whole time except for the swing itself, as a player has to lower theirs to attack.
     */
    private void engage(Mob attacker) {
        boolean inReach = body.getBoundingBox().expand(STRIKE_REACH).overlaps(attacker.getBoundingBox());
        if (!inReach && order == Order.FOLLOW) {
            ShieldArm.raise(body);
            steering.closeIn(attacker.getLocation(), MELEE_DISTANCE);
            return;
        }
        steering.stop();
        float yaw = FollowSteering.yawTowards(body.getLocation(), attacker.getLocation());
        body.setRotation(yaw, 0.0F);
        body.setBodyYaw(yaw);
        if (inReach && strikeCooldown == 0) {
            ShieldArm.lower(body);
            strike(attacker);
        } else {
            ShieldArm.raise(body);
        }
    }

    /**
     * @platform.both strike: The game's attack call deals nothing from a mannequin on either platform, so the
     *     damage goes through a mob-attack damage source that names the body. Tested on both.
     * @platform.paper strike: target.damage(amount, DamageSource) built with the body as cause. Tested.
     */
    private void strike(Mob attacker) {
        strikeCooldown = TICKS_BETWEEN_STRIKES;
        body.swingMainHand();
        // The vanilla attack call deals nothing from a mannequin, so damage goes through a damage source.
        double damage = body.getAttribute(Attribute.ATTACK_DAMAGE).getValue();
        double healthBefore = attacker.getHealth();
        attacker.damage(damage, DamageSource.builder(DamageType.MOB_ATTACK)
                .withCausingEntity(body)
                .withDirectEntity(body)
                .build());
        if (attacker.getHealth() < healthBefore) {
            // As for a player: a strike costs hunger only when it hurt its target.
            hunger.exert(HungerExertion.STRIKE);
        }
        say(String.format(Locale.ROOT, "struck %s for %.1f, it has %.1f left", attacker.getType(), damage, attacker.getHealth()));
    }

    private void noteOpponent(Mob attacker) {
        if (Objects.equals(attacker, opponent)) {
            return;
        }
        opponent = attacker;
        say(attacker == null ? "no opponent" : String.format(Locale.ROOT, "opponent %s at %.1f blocks",
                attacker.getType(), attacker.getLocation().distance(body.getLocation())));
    }

    /** A blocked hit takes no health, so the shield rule reports it. */
    void noteBlocked(double damage) {
        say(String.format(Locale.ROOT, "blocked %.1f damage with its shield", damage));
    }

    private void noteDamageTaken() {
        double health = body.getHealth();
        if (health < lastHealth) {
            say(String.format(Locale.ROOT, "took %.1f damage, %.1f left", lastHealth - health, health));
            hungerUpkeep.chargeHit(body);
        }
        lastHealth = health;
    }

    private void say(String event) {
        events.accept(event);
    }

    /** A fight never pulls the companion further from its owner than this; past it, following wins. */
    private boolean ownerWithinLeash() {
        Location at = owner.location();
        return at.getWorld() == body.getWorld()
                && FollowSteering.horizontalDistance(body.getLocation(), at) <= LEASH;
    }

    /** The nearest mob in sight range that is after the companion or its owner. */
    private Mob nearestAttacker() {
        Location here = body.getLocation();
        return body.getNearbyEntities(NOTICE_RANGE, NOTICE_RANGE, NOTICE_RANGE).stream()
                .filter(Mob.class::isInstance)
                .map(Mob.class::cast)
                .filter(mob -> !mob.isDead() && (body.equals(mob.getTarget()) || owner.isTargetOf(mob)))
                .min(Comparator.comparingDouble(mob -> mob.getLocation().distanceSquared(here)))
                .orElse(null);
    }

    /**
     * It comes back beside its owner 5 seconds after dying, or later: not while its owner is dead, and not
     * while a monster is close enough to put it straight back into the fight that killed it.
     */
    private void waitThenRespawn() {
        if (respawnCountdown == 0) {
            respawnCountdown = RESPAWN_TICKS;
            returnDelayed = false;
            sleep.wake(body);
            meal.interrupt(body);
            endErrandEarly();
            say("killed");
            owner.tell(NAME + " was killed. It comes back after 5 seconds, once no monster is within "
                    + (int) RETURN_CLEARANCE + " blocks of you.");
            return;
        }
        if (respawnCountdown > 1) {
            respawnCountdown--;
        } else if (safeToReturn()) {
            respawnCountdown = 0;
            spawnBody();
            returnFed();
        } else if (!returnDelayed) {
            returnDelayed = true;
            say("return delayed: its owner is dead or a monster is near");
        }
    }

    private boolean safeToReturn() {
        Location at = owner.location();
        return !owner.isDead() && at.getWorld().getNearbyEntities(at, RETURN_CLEARANCE, RETURN_CLEARANCE, RETURN_CLEARANCE).stream()
                .noneMatch(near -> near instanceof Enemy && !near.isDead());
    }

    /** A companion that returns after dying comes back as a respawned player does: full food level, 5 saturation. */
    private void returnFed() {
        hunger.respawn();
        say(String.format(Locale.ROOT, "returned fed: food %d of %d, saturation %.1f",
                hunger.foodLevel(), HungerRules.MAX_FOOD, hunger.saturation()));
    }

    private void spawnBody() {
        body = spawnBody(besideOwner(), skin);
        pack.dress(body);
        steering = new FollowSteering(body, hunger::canSprint);
        hungerUpkeep.forgetMovement();
        worker = new Worker(body, steering, pack, hunger, owner, this::say);
        opponent = null;
        lastHealth = body.getHealth();
        say("body spawned");
    }

    /**
     * A named, skinned body that can deal weapon damage and is never saved with the world.
     *
     * @platform.paper attack-attribute: registerAttribute(ATTACK_DAMAGE) on each body as it spawns. Tested.
     * @platform.paper not-saved: setPersistent(false) keeps the body out of the world save. Tested for the flag;
     *     a restart with a body out has not been tried.
     * @platform.neoforge not-saved: Not worked out yet.
     */
    static Mannequin spawnBody(Location at, ResolvableProfile skin) {
        return at.getWorld().spawn(at, Mannequin.class, false, fresh -> {
            Companions.mark(fresh);
            fresh.setPersistent(false);
            fresh.customName(Component.text(NAME));
            fresh.setCustomNameVisible(true);
            fresh.setDescription(null);
            fresh.setProfile(skin);
            fresh.registerAttribute(Attribute.ATTACK_DAMAGE);
        });
    }

    private Location besideOwner() {
        Location at = owner.location();
        double radians = Math.toRadians(at.getYaw());
        at.add(-Math.sin(radians) * SPAWN_DISTANCE, 0.0, Math.cos(radians) * SPAWN_DISTANCE);
        at.setYaw(at.getYaw() + 180.0F);
        at.setPitch(0.0F);
        return at;
    }
}
