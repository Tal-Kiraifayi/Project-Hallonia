package dev.hallonia.spike.core;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import java.util.function.Function;

/**
 * The hunger of one companion of the session, with what goes with it as on Paper: the healing and starving of its body
 * ({@link HungerUpkeep}), what a hit costs ({@link HealthWatch}), its meals out of its pack ({@link Meal}), and what is
 * stored of them ({@link KeptCondition}). It is the companion's and not its body's: a new body goes on with it.
 *
 * @param <B> the companion's body
 * @param <I> the platform's item
 */
public final class Nourishment<B extends BodyLife & BodyState, I> implements Feeding<B> {
    private final BodyPresence<B> presence;
    private final String name;
    private final Consumer<String> say;
    private final Consumer<String> tellOwner;
    private final Function<B, EatingBody<I>> asEating;
    private final Hunger hunger = new Hunger();
    private final HungerUpkeep upkeep;
    private final HealthWatch healthWatch;
    private final Meal<I> meal;
    /** Its present body, or its last one while it has none; null before the first. */
    private EatingBody<I> body;

    Nourishment(String name, BodyPresence<B> presence, Larder<I> larder, Foods<I> foods,
            Function<B, EatingBody<I>> asEating, Consumer<String> say, Consumer<String> tellOwner) {
        this.presence = presence;
        this.name = name;
        this.say = say;
        this.tellOwner = tellOwner;
        this.asEating = asEating;
        this.upkeep = new HungerUpkeep(name, hunger, say, tellOwner);
        this.healthWatch = new HealthWatch(say);
        this.meal = new Meal<>(larder, foods, hunger, say, name, tellOwner);
    }

    public Hunger hunger() {
        return hunger;
    }

    /** True while the Hunger effect is on its body. */
    public boolean hasTheHungerEffect() {
        return body != null && body.hungerEffect().isPresent();
    }

    /** What is to be stored of it now. Dead, it is stored as it will come back: fed, and at full health. */
    public KeptCondition<I> condition() {
        List<I> beside = new ArrayList<>(meal.keptForThePack());
        meal.inHand().ifPresent(beside::add);
        return presence.isDeadOrReturning() ? KeptCondition.fed(beside)
                : new KeptCondition<>(beside, hunger.foodLevel(), hunger.saturation(), presence.healthToStore());
    }

    /** For a companion that has just come: it is as it was stored, its body too, or the one still to be made. */
    public void isAsItWent(KeptCondition<I> stored) {
        becomes(stored);
        stored.health().ifPresent(health -> {
            if (body == null) {
                presence.firstBodyStartsAt(health);
            } else if (health > 0.0) {
                presence.body().ifPresent(its -> its.setHealth(Math.min(health, its.greatestHealth())));
                healthWatch.watch(body.health());
            }
        });
    }

    /**
     * For a new login of its owner's, whose stored record has the word: what it has beside its pack and how fed it is
     * are as stored there, and nothing of what it had is left. Its body and that one's health stay, as on Paper.
     */
    public void becomes(KeptCondition<I> stored) {
        meal.hasOnly(stored.beside());
        hunger.restore(stored.food(), stored.saturation());
        upkeep.restored();
    }

    /** For a companion that took another's place: it goes on with that one's hunger and what that one still kept. */
    public void takesOver(Nourishment<B, I> old) {
        hunger.takeOver(old.hunger);
        upkeep.adopted(old.upkeep);
        meal.takeOver(old.meal);
    }

    @Override
    public boolean maySprint() {
        return hunger.canSprint();
    }

    @Override
    public void struck() {
        hunger.exert(HungerExertion.STRIKE);
    }

    @Override
    public void isBackFed() {
        HungerUpkeep.cameBack(hunger, say);
    }

    @Override
    public void hasBody(B made) {
        body = asEating.apply(made);
        upkeep.forgetMovement();
        healthWatch.watch(body.health());
    }

    /** What its body did since the last tick is charged at the pace it was done, as on Paper. */
    @Override
    public void tick(TickParts parts, Steering steering) {
        parts.run(() -> healthWatch.noteDamageTaken(body.health(), () -> hunger.exhaust(body.costOfTheLastHit())));
        parts.run(() -> {
            upkeep.tick(body, steering);
            healthWatch.noteHealing(body.health());
        });
    }

    @Override
    public boolean isEating() {
        return meal.isEating();
    }

    @Override
    public void eat() {
        meal.tick(body);
    }

    @Override
    public void stopEating() {
        meal.interrupt(body);
    }

    @Override
    public void stopEatingAndKeep() {
        meal.interrupt(body, meal::keepUntilThereIsRoom);
    }

    /**
     * For the last moment of its owner's login, before their file is written: as {@link #stopEating}, but what has no
     * room in the pack goes to its owner, who is told where it is. What they do not take is kept beside the pack.
     */
    public void stopEatingAndGive(OwnersHands<I> owner) {
        meal.interrupt(body, left -> tellOwner.accept(PutAwayLines.mealWent(name, whereItWent(left, owner))));
    }

    private PutAwayLines.Place whereItWent(I left, OwnersHands<I> owner) {
        try {
            return owner.take(left, meal::keepUntilThereIsRoom);
        } catch (RuntimeException nothingTaken) {
            meal.keepUntilThereIsRoom(left);
            say.accept("could not give " + left + " to their owner; they keep it: " + nothingTaken);
            return PutAwayLines.Place.KEPT;
        }
    }
}
