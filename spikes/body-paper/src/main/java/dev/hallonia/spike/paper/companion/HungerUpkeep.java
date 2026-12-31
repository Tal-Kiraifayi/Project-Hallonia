package dev.hallonia.spike.paper.companion;

import dev.hallonia.spike.core.Hunger;
import dev.hallonia.spike.core.HungerDifficulty;
import dev.hallonia.spike.core.HungerExertion;
import dev.hallonia.spike.core.HungerRules;
import dev.hallonia.spike.paper.world.FollowSteering;
import java.util.Locale;
import java.util.function.Consumer;
import org.bukkit.Difficulty;
import org.bukkit.GameRules;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.attribute.Attribute;
import org.bukkit.damage.DamageSource;
import org.bukkit.damage.DamageType;
import org.bukkit.entity.Mannequin;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.EntityRegainHealthEvent;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;

/**
 * Joins a companion's {@link Hunger} to its body, once a tick: it charges the hunger for what the body did
 * since the last tick (sprinting, swimming, jumping, a hit taken, the Hunger effect), then gives the body
 * the healing or starvation the hunger works out. The rules are all in {@link Hunger}; this only reads and
 * writes the body.
 *
 * @platform.both hunger: The game keeps food level, saturation and exhaustion for players only, so a
 *     companion's hunger is Hallonia's own model, ticked by the adapter. Tested on Paper.
 * @platform.paper hunger-movement: The body's change of place between two plugin ticks, with the steering's
 *     word on whether it was sprinting; a mannequin has no sprint flag to read. Tested.
 * @platform.neoforge hunger-movement: The same from the body's position in the entity tick event. Not built.
 * @platform.paper hunger-jump: The API reports no jump, so one is counted when the body leaves the ground
 *     moving up while the steering is jumping an obstacle. Tested.
 * @platform.neoforge hunger-jump: LivingEvent.LivingJumpEvent fires for the game's own jumpFromGround. Not built.
 * @platform.both hunger-effect: The Hunger status effect acts on players only (HungerMobEffect), so the
 *     adapter reads it off the body and charges the hunger for it. Tested on Paper.
 * @platform.paper hunger-effect: getPotionEffect(PotionEffectType.HUNGER). Tested.
 * @platform.neoforge hunger-effect: getEffect(MobEffects.HUNGER). Not built.
 * @platform.paper hunger-hit-cost: getLastDamageCause().getDamageSource().getDamageType().getExhaustion(),
 *     read when the body's health has dropped. Tested.
 * @platform.neoforge hunger-hit-cost: DamageSource.getFoodExhaustion() in LivingDamageEvent.Post. Not built.
 * @platform.paper hunger-health: heal(amount, RegainReason.SATIATED), and damage(1, a STARVE damage source). Tested.
 * @platform.neoforge hunger-health: heal(float), and hurtServer(level, damageSources().starve(), 1). Not built.
 * @platform.paper hunger-world-rules: World.getDifficulty() and getGameRuleValue(GameRules.NATURAL_HEALTH_REGENERATION).
 *     Tested on normal difficulty only.
 * @platform.neoforge hunger-world-rules: level.getDifficulty() and getGameRules().get(GameRules.NATURAL_HEALTH_REGENERATION).
 *     Not built.
 */
public final class HungerUpkeep {
    /** jumpFromGround gives a body 0.42 upwards, which reads as 0.33 one tick later; a step up a slab gives none. */
    private static final double JUMP_LIFT = 0.2;

    /** The name of the companion whose hunger it keeps, which the owner's line carries. */
    private final String name;
    private final Hunger hunger;
    private final Consumer<String> say;
    private final Consumer<String> tellOwner;
    private Location lastPosition;
    private boolean wasOnGround;
    private EntityDamageEvent lastHitCharged;
    private int lastFoodLevel;
    private Hunger.State lastState = Hunger.State.STEADY;

    public HungerUpkeep(String name, Hunger hunger, Consumer<String> say, Consumer<String> tellOwner) {
        this.name = name;
        this.hunger = hunger;
        this.say = say;
        this.tellOwner = tellOwner;
        this.lastFoodLevel = hunger.foodLevel();
    }

    /** Call when the companion has a new body, or its body was put somewhere without walking there. */
    public void forgetMovement() {
        lastPosition = null;
    }

    /**
     * Call when the hunger was set by another's ({@link Hunger#takeOver}): what it last read is what it reads now, and
     * its state is the other's, so that the first tick reports no change that never happened, nor tells the owner so.
     */
    public void adopted(HungerUpkeep old) {
        lastFoodLevel = hunger.foodLevel();
        lastState = old.lastState;
    }

    /** Call when the hunger was set from the stored record: the first tick reports no change that never happened. */
    public void restored() {
        lastFoodLevel = hunger.foodLevel();
    }

    /** Call when the body's health has dropped: a hit costs what its damage type says (0.1 for most, 0 for a fall). */
    void chargeHit(Mannequin body) {
        EntityDamageEvent hit = body.getLastDamageCause();
        if (hit != null && hit != lastHitCharged) {
            lastHitCharged = hit;
            hunger.exhaust(hit.getDamageSource().getDamageType().getExhaustion());
        }
    }

    /** Call once a tick, before the steering decides this tick's movement. */
    public void tick(Mannequin body, FollowSteering steering) {
        chargeMovement(body, steering);
        chargeHungerEffect(body);
        boolean naturalRegeneration = naturalRegeneration(body.getWorld());
        float maxHealth = (float) body.getAttribute(Attribute.MAX_HEALTH).getValue();
        Hunger.HealthChange change = hunger.tick(difficulty(body.getWorld()), naturalRegeneration, (float) body.getHealth(), maxHealth);
        apply(change, body);
        report(hunger.state(naturalRegeneration, body.getHealth() < maxHealth));
    }

    /** Which branch the game's food tick is on for this body now: fast healing, healing, steady or starving. */
    public static Hunger.State stateOf(Hunger hunger, Mannequin body) {
        double maxHealth = body.getAttribute(Attribute.MAX_HEALTH).getValue();
        return hunger.state(naturalRegeneration(body.getWorld()), body.getHealth() < maxHealth);
    }

    /** What the hunger and the body's health read now, for a person. */
    public static String describe(Hunger hunger, Mannequin body) {
        World world = body.getWorld();
        double maxHealth = body.getAttribute(Attribute.MAX_HEALTH).getValue();
        Hunger.State state = hunger.state(naturalRegeneration(world), body.getHealth() < maxHealth);
        return String.format(Locale.ROOT, "food %d of %d, saturation %.1f, exhaustion %.2f of %.0f; health %.1f of %.1f, %s%s%s",
                hunger.foodLevel(), HungerRules.MAX_FOOD, hunger.saturation(), hunger.exhaustion(), HungerRules.EXHAUSTION_DROP,
                body.getHealth(), maxHealth, wording(state),
                hunger.canSprint() ? "" : "; too hungry to sprint",
                world.getDifficulty() == Difficulty.PEACEFUL ? "; the world is on peaceful, where food never drops and refills by itself" : "");
    }

    private void chargeMovement(Mannequin body, FollowSteering steering) {
        Location here = body.getLocation();
        boolean onGround = body.isOnGround();
        if (lastPosition != null && lastPosition.getWorld() == here.getWorld()) {
            chargeDistance(body, steering, here);
            chargeJump(body, steering, onGround);
        }
        lastPosition = here;
        wasOnGround = onGround;
    }

    /**
     * ServerPlayer.checkMovementStatistics: with eyes under water the whole distance counts, in water with
     * the head out the distance along the ground, and on the ground only sprinting costs anything.
     */
    private void chargeDistance(Mannequin body, FollowSteering steering, Location here) {
        double along = FollowSteering.horizontalDistance(lastPosition, here);
        if (body.isUnderWater()) {
            hunger.swam(lastPosition.distance(here));
        } else if (body.isInWater()) {
            hunger.swam(along);
        } else if (body.isOnGround() && steering.isSprinting()) {
            hunger.sprinted(along);
        }
    }

    private void chargeJump(Mannequin body, FollowSteering steering, boolean onGround) {
        boolean tookOff = wasOnGround && !onGround && body.getVelocity().getY() > JUMP_LIFT;
        if (tookOff && steering.isJumpingObstacle()) {
            hunger.exert(steering.isSprinting() ? HungerExertion.SPRINT_JUMP : HungerExertion.JUMP);
        }
    }

    private void chargeHungerEffect(Mannequin body) {
        PotionEffect effect = body.getPotionEffect(PotionEffectType.HUNGER);
        if (effect != null) {
            hunger.hungerEffectTick(effect.getAmplifier());
        }
    }

    private static void apply(Hunger.HealthChange change, Mannequin body) {
        if (change.healed() > 0.0F) {
            body.heal(change.healed(), EntityRegainHealthEvent.RegainReason.SATIATED);
        }
        if (change.starved() > 0.0F) {
            body.damage(change.starved(), DamageSource.builder(DamageType.STARVE).build());
        }
    }

    /** A mannequin has no hunger bar, so each drop in food level and each change of state goes to the log. */
    private void report(Hunger.State state) {
        int foodLevel = hunger.foodLevel();
        if (foodLevel < lastFoodLevel) {
            say.accept(String.format(Locale.ROOT, "hungrier: food %d of %d", foodLevel, HungerRules.MAX_FOOD));
            if (!hunger.canSprint() && lastFoodLevel > HungerRules.SPRINT_LEVEL) {
                say.accept("too hungry to sprint");
                tellOwner.accept(name + " is too hungry to sprint. They eat food from their pack by themselves.");
            }
        }
        lastFoodLevel = foodLevel;
        if (state != lastState) {
            say.accept("hunger: " + wording(state));
            lastState = state;
        }
    }

    private static String wording(Hunger.State state) {
        return switch (state) {
            case FAST_HEALING -> "healing fast from saturation";
            case HEALING -> "healing slowly from food";
            case STARVING -> "starving";
            case STEADY -> "not healing or starving";
        };
    }

    private static HungerDifficulty difficulty(World world) {
        return switch (world.getDifficulty()) {
            case PEACEFUL -> HungerDifficulty.PEACEFUL;
            case EASY -> HungerDifficulty.EASY;
            case NORMAL -> HungerDifficulty.NORMAL;
            case HARD -> HungerDifficulty.HARD;
        };
    }

    private static boolean naturalRegeneration(World world) {
        return Boolean.TRUE.equals(world.getGameRuleValue(GameRules.NATURAL_HEALTH_REGENERATION));
    }
}
