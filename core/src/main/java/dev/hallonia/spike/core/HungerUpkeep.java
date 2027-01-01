package dev.hallonia.spike.core;

import java.util.Locale;
import java.util.OptionalInt;
import java.util.function.Consumer;

/**
 * Joins a companion's {@link Hunger} to its body, once a tick: it charges the hunger for what the body did
 * since the last tick (sprinting, swimming, jumping, a hit taken, the Hunger effect), then gives the body
 * the healing or starvation the hunger works out. The rules are all in {@link Hunger}; this only reads and
 * writes the body ({@link HungryBody}).
 *
 * @platform.both hunger: The game keeps food level, saturation and exhaustion for players only, so a
 *     companion's hunger is Hallonia's own model, ticked by the adapter. Tested on Paper.
 */
public final class HungerUpkeep {
    /** jumpFromGround gives a body 0.42 upwards, which reads as 0.33 one tick later; a step up a slab gives none. */
    private static final double JUMP_LIFT = 0.2;

    /** The name of the companion whose hunger it keeps, which the owner's line carries. */
    private final String name;
    private final Hunger hunger;
    private final Consumer<String> say;
    private final Consumer<String> tellOwner;
    /** Null until the first tick, and after {@link #forgetMovement}. */
    private Position lastPosition;
    private boolean wasOnGround;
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

    /** Call when its companion came back after a death: fed, as a respawned player is ({@link Hunger#respawn}). */
    public static void cameBack(Hunger hunger, Consumer<String> say) {
        hunger.respawn();
        say.accept(String.format(Locale.ROOT, "returned fed: food %d of %d, saturation %.1f",
                hunger.foodLevel(), HungerRules.MAX_FOOD, hunger.saturation()));
    }

    /** Call once a tick, before the steering decides this tick's movement. */
    public void tick(HungryBody body, Steering steering) {
        chargeMovement(body, steering);
        chargeHungerEffect(body);
        boolean naturalRegeneration = body.healsNaturally();
        float maxHealth = (float) body.greatestHealth();
        Hunger.HealthChange change =
                hunger.tick(body.difficulty(), naturalRegeneration, (float) body.health(), maxHealth);
        apply(change, body);
        report(hunger.state(naturalRegeneration, body.health() < maxHealth));
    }

    /** Which branch the game's food tick is on for this body now: fast healing, healing, steady or starving. */
    public static Hunger.State stateOf(Hunger hunger, HungryBody body) {
        double maxHealth = body.greatestHealth();
        return hunger.state(body.healsNaturally(), body.health() < maxHealth);
    }

    /** What the hunger and the body's health read now, for a person. */
    public static String describe(Hunger hunger, HungryBody body) {
        double maxHealth = body.greatestHealth();
        Hunger.State state = hunger.state(body.healsNaturally(), body.health() < maxHealth);
        return String.format(Locale.ROOT, "food %d of %d, saturation %.1f, exhaustion %.2f of %.0f; health %.1f of %.1f,"
                        + " %s%s%s",
                hunger.foodLevel(), HungerRules.MAX_FOOD, hunger.saturation(), hunger.exhaustion(),
                HungerRules.EXHAUSTION_DROP, body.health(), maxHealth, wording(state),
                hunger.canSprint() ? "" : "; too hungry to sprint", body.difficulty() == HungerDifficulty.PEACEFUL
                        ? "; the world is on peaceful, where food never drops and refills by itself" : "");
    }

    private void chargeMovement(HungryBody body, Steering steering) {
        Position here = body.at();
        boolean onGround = body.isOnTheGround();
        if (lastPosition != null && lastPosition.world().equals(here.world())) {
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
    private void chargeDistance(HungryBody body, Steering steering, Position here) {
        double along = HorizontalDistance.between(lastPosition.x(), lastPosition.z(), here.x(), here.z());
        if (body.isUnderWater()) {
            hunger.swam(Math.sqrt(lastPosition.squaredDistanceTo(here)));
        } else if (body.isInWater()) {
            hunger.swam(along);
        } else if (body.isOnTheGround() && steering.isSprinting()) {
            hunger.sprinted(along);
        }
    }

    private void chargeJump(HungryBody body, Steering steering, boolean onGround) {
        boolean tookOff = wasOnGround && !onGround && body.upwardSpeed() > JUMP_LIFT;
        if (tookOff && steering.isJumpingObstacle()) {
            hunger.exert(steering.isSprinting() ? HungerExertion.SPRINT_JUMP : HungerExertion.JUMP);
        }
    }

    private void chargeHungerEffect(HungryBody body) {
        OptionalInt effect = body.hungerEffect();
        if (effect.isPresent()) {
            hunger.hungerEffectTick(effect.getAsInt());
        }
    }

    private static void apply(Hunger.HealthChange change, HungryBody body) {
        if (change.healed() > 0.0F) {
            body.heal(change.healed());
        }
        if (change.starved() > 0.0F) {
            body.starve(change.starved());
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
}
