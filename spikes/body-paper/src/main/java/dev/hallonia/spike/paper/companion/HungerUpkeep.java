package dev.hallonia.spike.paper.companion;

import dev.hallonia.spike.core.Hunger;
import dev.hallonia.spike.core.HungerDifficulty;
import dev.hallonia.spike.core.HungryBody;
import dev.hallonia.spike.core.Position;
import dev.hallonia.spike.paper.owner.Locations;
import dev.hallonia.spike.paper.world.FollowSteering;
import java.util.OptionalInt;
import java.util.function.Consumer;
import org.bukkit.GameRules;
import org.bukkit.attribute.Attribute;
import org.bukkit.damage.DamageSource;
import org.bukkit.damage.DamageType;
import org.bukkit.entity.Mannequin;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.EntityRegainHealthEvent;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;

/**
 * The core's {@link dev.hallonia.spike.core.HungerUpkeep} over a mannequin: what the hunger asks of the body and its
 * world, and the healing and starving it gives.
 *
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
    private final Hunger hunger;
    private final dev.hallonia.spike.core.HungerUpkeep rules;
    private EntityDamageEvent lastHitCharged;

    public HungerUpkeep(String name, Hunger hunger, Consumer<String> say, Consumer<String> tellOwner) {
        this.hunger = hunger;
        this.rules = new dev.hallonia.spike.core.HungerUpkeep(name, hunger, say, tellOwner);
    }

    /** {@link dev.hallonia.spike.core.HungerUpkeep#forgetMovement}. */
    public void forgetMovement() {
        rules.forgetMovement();
    }

    /** {@link dev.hallonia.spike.core.HungerUpkeep#adopted}. */
    public void adopted(HungerUpkeep old) {
        rules.adopted(old.rules);
    }

    /** {@link dev.hallonia.spike.core.HungerUpkeep#restored}. */
    public void restored() {
        rules.restored();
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
        rules.tick(new HungryMannequin(body), steering.rules());
    }

    /** {@link dev.hallonia.spike.core.HungerUpkeep#stateOf}. */
    public static Hunger.State stateOf(Hunger hunger, Mannequin body) {
        return dev.hallonia.spike.core.HungerUpkeep.stateOf(hunger, new HungryMannequin(body));
    }

    /** What the hunger and the body's health read now, for a person. */
    public static String describe(Hunger hunger, Mannequin body) {
        return dev.hallonia.spike.core.HungerUpkeep.describe(hunger, new HungryMannequin(body));
    }

    private record HungryMannequin(Mannequin body) implements HungryBody {
        @Override
        public Position at() {
            return Locations.position(body.getLocation());
        }

        @Override
        public boolean isOnTheGround() {
            return body.isOnGround();
        }

        @Override
        public boolean isUnderWater() {
            return body.isUnderWater();
        }

        @Override
        public boolean isInWater() {
            return body.isInWater();
        }

        @Override
        public double upwardSpeed() {
            return body.getVelocity().getY();
        }

        @Override
        public OptionalInt hungerEffect() {
            PotionEffect effect = body.getPotionEffect(PotionEffectType.HUNGER);
            return effect == null ? OptionalInt.empty() : OptionalInt.of(effect.getAmplifier());
        }

        @Override
        public double health() {
            return body.getHealth();
        }

        @Override
        public double greatestHealth() {
            return body.getAttribute(Attribute.MAX_HEALTH).getValue();
        }

        @Override
        public void heal(float health) {
            body.heal(health, EntityRegainHealthEvent.RegainReason.SATIATED);
        }

        @Override
        public void starve(float health) {
            body.damage(health, DamageSource.builder(DamageType.STARVE).build());
        }

        @Override
        public HungerDifficulty difficulty() {
            return switch (body.getWorld().getDifficulty()) {
                case PEACEFUL -> HungerDifficulty.PEACEFUL;
                case EASY -> HungerDifficulty.EASY;
                case NORMAL -> HungerDifficulty.NORMAL;
                case HARD -> HungerDifficulty.HARD;
            };
        }

        @Override
        public boolean healsNaturally() {
            return Boolean.TRUE.equals(body.getWorld().getGameRuleValue(GameRules.NATURAL_HEALTH_REGENERATION));
        }
    }
}
