package dev.hallonia.spike.paper.fight;

import dev.hallonia.spike.core.Hunger;
import dev.hallonia.spike.core.HungerExertion;
import dev.hallonia.spike.paper.owner.Owner;
import dev.hallonia.spike.paper.world.FollowSteering;
import java.util.Comparator;
import java.util.Locale;
import java.util.Objects;
import java.util.function.Consumer;
import java.util.function.Predicate;
import org.bukkit.Location;
import org.bukkit.attribute.Attribute;
import org.bukkit.damage.DamageSource;
import org.bukkit.damage.DamageType;
import org.bukkit.entity.AbstractVillager;
import org.bukkit.entity.Entity;
import org.bukkit.entity.IronGolem;
import org.bukkit.entity.Mannequin;
import org.bukkit.entity.Mob;
import org.bukkit.entity.Snowman;
import org.bukkit.entity.Tameable;

/**
 * How a companion fights: which mob it turns on, closing in, facing it, striking when in reach and when its
 * strike has cooled down, and keeping its shield up in between. Whether it fights at all this tick is the
 * companion's call. It outlives each body, so the strike cooldown carries over a return from death.
 */
public final class Fight {
    private static final double STRIKE_REACH = 3.0;
    private static final double NOTICE_RANGE = 10.0;
    private static final double MELEE_DISTANCE = 1.5;
    private static final int TICKS_BETWEEN_STRIKES = 12;

    private final Owner owner;
    private final Hunger hunger;
    private final Consumer<String> say;
    private Mob opponent;
    private int strikeCooldown;

    public Fight(Owner owner, Hunger hunger, Consumer<String> say) {
        this.owner = owner;
        this.hunger = hunger;
        this.say = say;
    }

    /** Call once each tick the body is alive, before anything else in the fight. */
    public void coolDown() {
        strikeCooldown = Math.max(0, strikeCooldown - 1);
    }

    /** The mob it is fighting now, or null. The loop's snapshot reads it. */
    public Mob opponent() {
        return opponent;
    }

    /** A new body has no opponent yet. */
    public void forgetOpponent() {
        opponent = null;
    }

    /**
     * The nearest mob in sight range that is after the companion, its owner or an animal its owner has tamed. What is
     * after the companion or its owner is fought as it always was, a pet of the owner's too. For a pet's sake alone it
     * spares what a pet may fight with and the owner would not want hit: any tamed animal (anyone's, the owner's own
     * pets too), a golem a village or a player made, a villager or a wandering trader.
     *
     * @platform.paper defend-pets: Mob#getTarget, and Tameable#isTamed and getOwnerUniqueId for "tamed by its owner",
     *     a sitting pet too (the game's own tamed state and owner, not the sitting pose); IronGolem, Snowman, a golem
     *     of copper by its type's name, and AbstractVillager. Tested with proxies; the server checks have not run.
     * @platform.neoforge defend-pets: TamableAnimal#isTame and getOwnerUUID, and Mob#getTarget. Not built.
     */
    public Mob nearestAttacker(Mannequin body) {
        return nearestAttacker(body, mob -> true);
    }

    /**
     * As {@link #nearestAttacker}, among those already within strike reach: for a body out past its owner's leash on
     * the walk to bed, which defends itself and goes no further after anything.
     */
    public Mob nearestAttackerInReach(Mannequin body) {
        return nearestAttacker(body, mob -> body.getBoundingBox().expand(STRIKE_REACH).overlaps(mob.getBoundingBox()));
    }

    private Mob nearestAttacker(Mannequin body, Predicate<Mob> counts) {
        Location here = body.getLocation();
        return body.getNearbyEntities(NOTICE_RANGE, NOTICE_RANGE, NOTICE_RANGE).stream()
                .filter(Mob.class::isInstance)
                .map(Mob.class::cast)
                .filter(mob -> !mob.isDead() && isAfterOneItDefends(mob, body) && counts.test(mob))
                .min(Comparator.comparingDouble(mob -> mob.getLocation().distanceSquared(here)))
                .orElse(null);
    }

    /** Itself, its owner and the owner's pets are one rule: the nearest attacker of any of them comes first. */
    private boolean isAfterOneItDefends(Mob mob, Mannequin body) {
        boolean afterItselfOrItsOwner = body.equals(mob.getTarget()) || owner.isTargetOf(mob);
        return afterItselfOrItsOwner || (isOwnersPetHere(mob.getTarget(), body) && !isSparedForAPet(mob));
    }

    /** A pet counts as one to defend only while it is valid and in the companion's world; no further distance limit. */
    private boolean isOwnersPetHere(Entity entity, Mannequin body) {
        return isOwnersPet(entity) && entity.isValid() && entity.getWorld().equals(body.getWorld());
    }

    /** Any tamed animal, a golem a village or a player made, a villager or a trader: not hit for a pet's sake. */
    private static boolean isSparedForAPet(Mob mob) {
        return mob instanceof Tameable pet && pet.isTamed()
                || mob instanceof IronGolem || mob instanceof Snowman || mob instanceof AbstractVillager
                || mob.getType().name().equals("COPPER_GOLEM");
    }

    /** What the game says: a tameable that is tamed, by this owner. Sitting or not does not matter. */
    private boolean isOwnersPet(Entity entity) {
        return entity instanceof Tameable pet && pet.isTamed() && owner.hasId(pet.getOwnerUniqueId());
    }

    /** Logs a change of opponent, including to none. */
    public void noteOpponent(Mob attacker, Mannequin body) {
        if (Objects.equals(attacker, opponent)) {
            return;
        }
        opponent = attacker;
        say.accept(attacker == null ? "no opponent" : String.format(Locale.ROOT, "opponent %s at %.1f blocks",
                attacker.getType(), attacker.getLocation().distance(body.getLocation())));
    }

    /**
     * While something is after the companion or its owner, the attacker has its attention, not the owner:
     * it closes in (unless told to hold), keeps facing the attacker, and strikes when in reach. Its shield
     * is up the whole time except for the swing itself, as a player has to lower theirs to attack.
     */
    public void engage(Mannequin body, FollowSteering steering, Mob attacker, boolean mayCloseIn) {
        boolean inReach = body.getBoundingBox().expand(STRIKE_REACH).overlaps(attacker.getBoundingBox());
        if (!inReach && mayCloseIn) {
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
            strike(body, attacker);
        } else {
            ShieldArm.raise(body);
        }
    }

    /**
     * @platform.both strike: The game's attack call deals nothing from a mannequin on either platform, so the
     *     damage goes through a mob-attack damage source that names the body. Tested on both.
     * @platform.paper strike: target.damage(amount, DamageSource) built with the body as cause. Tested.
     */
    private void strike(Mannequin body, Mob attacker) {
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
        say.accept(String.format(Locale.ROOT, "struck %s for %.1f, it has %.1f left", attacker.getType(), damage, attacker.getHealth()));
    }
}
