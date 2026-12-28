package dev.hallonia.spike.core;

/**
 * A companion's hunger: food level, saturation and exhaustion, with a player's arithmetic (FoodData in the
 * game's code). The game keeps these for players only, so this is Hallonia's own copy of the rules. It
 * decides; the body's adapter reports what the body did and carries out the healing or starvation it
 * returns. No Bukkit imports: this belongs in the core.
 *
 * <p>Anything that costs effort charges it here: {@link #exert} for a single action, {@link #sprinted} and
 * {@link #swam} for distance, {@link #exhaust} for an amount the game supplies (a damage type's cost).
 */
public final class Hunger {
    /** What hunger is doing to health right now. */
    public enum State { FAST_HEALING, HEALING, STARVING, STEADY }

    /** What one tick of hunger does to the body. Usually nothing. */
    public record HealthChange(float healed, float starved) {
        static final HealthChange NONE = new HealthChange(0.0F, 0.0F);
    }

    private int foodLevel = HungerRules.MAX_FOOD;
    private float saturation = HungerRules.START_SATURATION;
    private float exhaustion;
    private int healthTimer;
    private int age;

    public int foodLevel() {
        return foodLevel;
    }

    public float saturation() {
        return saturation;
    }

    public float exhaustion() {
        return exhaustion;
    }

    /** FoodData.needsFood: a player may eat ordinary food only below a full food level. */
    public boolean needsFood() {
        return foodLevel < HungerRules.MAX_FOOD;
    }

    /** FoodData.hasEnoughFood: sprinting needs more than 6. */
    public boolean canSprint() {
        return foodLevel > HungerRules.SPRINT_LEVEL;
    }

    /**
     * As a respawned player: a new FoodData. ServerPlayer.restoreFrom copies the old one only for a player
     * who comes back from the End, not for one who died.
     */
    public void respawn() {
        set(HungerRules.MAX_FOOD, HungerRules.START_SATURATION);
    }

    /** For testing: sets the food level and saturation outright, with no exhaustion built up. */
    public void set(int newFoodLevel, float newSaturation) {
        foodLevel = Math.clamp(newFoodLevel, 0, HungerRules.MAX_FOOD);
        saturation = Math.clamp(newSaturation, 0.0F, (float) foodLevel);
        exhaustion = 0.0F;
        healthTimer = 0;
    }

    /**
     * As it was when its owner left, from the stored record: the food level and the saturation, which on peaceful can
     * be above the food level. Exhaustion and the timers are not stored and start anew.
     */
    public void restore(int storedFoodLevel, double storedSaturation) {
        set(storedFoodLevel, 0.0F);
        saturation = Math.max(0.0F, (float) storedSaturation);
    }

    /**
     * Takes over everything of another hunger: food level, saturation, exhaustion and both timers, so that a companion
     * that takes the place of another goes on exactly where the other was, with the same ticks to its next heal.
     * Nothing of the other is changed.
     */
    public void takeOver(Hunger other) {
        foodLevel = other.foodLevel;
        saturation = other.saturation;
        exhaustion = other.exhaustion;
        healthTimer = other.healthTimer;
        age = other.age;
    }

    /** FoodData.add: food is capped at 20, and saturation at the new food level. */
    public void eat(int nutrition, float saturationGain) {
        foodLevel = Math.clamp(foodLevel + nutrition, 0, HungerRules.MAX_FOOD);
        saturation = Math.clamp(saturation + saturationGain, 0.0F, (float) foodLevel);
    }

    /** FoodData.addExhaustion. */
    public void exhaust(float amount) {
        exhaustion = Math.min(exhaustion + amount, HungerRules.MAX_EXHAUSTION);
    }

    public void exert(HungerExertion action) {
        exhaust(action.exhaustion());
    }

    /** One tick's sprinting on the ground. */
    public void sprinted(double blocks) {
        exhaust(HungerRules.SPRINT_PER_BLOCK * centimetres(blocks) / HungerRules.CENTIMETRES_PER_BLOCK);
    }

    /** One tick's movement in water. */
    public void swam(double blocks) {
        exhaust(HungerRules.SWIM_PER_BLOCK * centimetres(blocks) / HungerRules.CENTIMETRES_PER_BLOCK);
    }

    /** One tick under the Hunger effect. The amplifier is 0 for level I. */
    public void hungerEffectTick(int amplifier) {
        exhaust(HungerRules.HUNGER_EFFECT_PER_TICK * (amplifier + 1));
    }

    /** ServerPlayer.checkMovementStatistics rounds each tick's movement to whole centimetres before charging it. */
    private static int centimetres(double blocks) {
        return Math.round((float) blocks * HungerRules.CENTIMETRES_PER_BLOCK);
    }

    /** FoodData.tick's choice of branch, in its order: fast healing, slow healing, starving, or nothing. */
    public State state(boolean naturalRegeneration, boolean hurt) {
        if (naturalRegeneration && hurt && saturation > 0.0F && foodLevel >= HungerRules.MAX_FOOD) {
            return State.FAST_HEALING;
        }
        if (naturalRegeneration && hurt && foodLevel >= HungerRules.HEAL_LEVEL) {
            return State.HEALING;
        }
        return foodLevel <= 0 ? State.STARVING : State.STEADY;
    }

    /**
     * One tick, as ServerPlayer.doTick runs it: peaceful's top-up first, then exhaustion is spent, then
     * health is given or taken. The caller applies the result to the body.
     */
    public HealthChange tick(HungerDifficulty difficulty, boolean naturalRegeneration, float health, float maxHealth) {
        age++;
        boolean peaceful = difficulty == HungerDifficulty.PEACEFUL;
        float topUp = peaceful && naturalRegeneration ? peacefulTopUp(isHurt(health, maxHealth)) : 0.0F;
        spendExhaustion(peaceful);
        float healthNow = Math.min(health + topUp, maxHealth);
        State state = state(naturalRegeneration, isHurt(healthNow, maxHealth));
        if (state == State.STEADY) {
            healthTimer = 0;
            return change(topUp, 0.0F);
        }
        healthTimer++;
        if (healthTimer < (state == State.FAST_HEALING ? HungerRules.SATURATED_HEALTH_TICKS : HungerRules.HEALTH_TICKS)) {
            return change(topUp, 0.0F);
        }
        healthTimer = 0;
        return switch (state) {
            case FAST_HEALING -> change(topUp + healFromSaturation(), 0.0F);
            case HEALING -> change(topUp + healFromFood(), 0.0F);
            default -> change(topUp, difficulty.starves(healthNow) ? HungerRules.HEALTH_STEP : 0.0F);
        };
    }

    /** Above 4 exhaustion, 4 of it is spent on a point of saturation, or of food once saturation is gone. */
    private void spendExhaustion(boolean peaceful) {
        if (exhaustion <= HungerRules.EXHAUSTION_DROP) {
            return;
        }
        exhaustion -= HungerRules.EXHAUSTION_DROP;
        if (saturation > 0.0F) {
            saturation = Math.max(saturation - 1.0F, 0.0F);
        } else if (!peaceful) {
            foodLevel = Math.max(foodLevel - 1, 0);
        }
    }

    /** Spends up to 6 saturation at once: a full 6 heals one health point. */
    private float healFromSaturation() {
        float spent = Math.min(saturation, HungerRules.EXHAUSTION_PER_HEALTH);
        exhaust(spent);
        return spent / HungerRules.EXHAUSTION_PER_HEALTH;
    }

    private float healFromFood() {
        exhaust(HungerRules.EXHAUSTION_PER_HEALTH);
        return HungerRules.HEALTH_STEP;
    }

    /** ServerPlayer.tickRegeneration: on peaceful, health, saturation and food come back by themselves. */
    private float peacefulTopUp(boolean hurt) {
        if (age % HungerRules.PEACEFUL_FOOD_TICKS == 0 && needsFood()) {
            foodLevel++;
        }
        if (age % HungerRules.PEACEFUL_HEALTH_TICKS != 0) {
            return 0.0F;
        }
        if (saturation < HungerRules.MAX_SATURATION) {
            saturation += 1.0F;
        }
        return hurt ? HungerRules.HEALTH_STEP : 0.0F;
    }

    /** Player.isHurt: alive and below full health. */
    private static boolean isHurt(float health, float maxHealth) {
        return health > 0.0F && health < maxHealth;
    }

    private static HealthChange change(float healed, float starved) {
        return healed == 0.0F && starved == 0.0F ? HealthChange.NONE : new HealthChange(healed, starved);
    }
}
