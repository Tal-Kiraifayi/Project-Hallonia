package dev.hallonia.spike.core;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;

/** Expectations from Paper's checks of a meal: hunger_eats_bread, hunger_golden_apple, hunger_stew_bowl and others. */
class MealTest {
    private final FakeMealGame game = new FakeMealGame();
    private final Hunger hunger = new Hunger();
    private final List<String> said = new ArrayList<>();
    private final List<String> told = new ArrayList<>();
    private final Meal<String> meal = new Meal<>(game, game, hunger, said::add, "Wren", told::add);

    private void eatsToTheEnd() {
        meal.tick(game);
        assertTrue(meal.isEating(), "the scene");
        game.mealRunsOut();
        meal.tick(game);
    }

    @Test
    void breadWaitsUntilNoneOfItIsWasted() {
        game.pack.add("bread");
        hunger.set(16, 0.0F);
        meal.tick(game);
        assertFalse(meal.isEating());
        hunger.set(15, 0.0F);
        eatsToTheEnd();
        assertEquals(20, hunger.foodLevel());
        assertEquals(6.0F, hunger.saturation());
        assertEquals(List.of(), game.pack, "used up");
        assertEquals("sword", game.hand);
        assertEquals(List.of("eating bread", "ate bread: food 20 of 20, saturation 6.0"), said);
    }

    @Test
    void hurtItEatsAsSoonAsAPlayerMay() {
        game.pack.add("bread");
        game.health = 15.0;
        meal.tick(game);
        assertFalse(meal.isEating(), "full");
        hunger.set(19, 0.0F);
        meal.tick(game);
        assertTrue(meal.isEating());
    }

    @Test
    void aGoldenAppleIsKeptForTroubleAndComesBeforeTheBread() {
        game.pack.addAll(List.of("bread", "golden_apple"));
        hunger.set(10, 0.0F);
        game.health = 10.0;
        meal.tick(game);
        assertEquals(Optional.of("golden_apple"), meal.inHand());
        game.effects.add("golden_apple");
        game.mealRunsOut();
        meal.tick(game);
        assertEquals("ate golden_apple: food 14 of 20, saturation 9.6; it now has regeneration", said.getLast());
    }

    @Test
    void aBowlGoesIntoThePack() {
        game.pack.add("stew");
        hunger.set(10, 0.0F);
        eatsToTheEnd();
        assertEquals(List.of("bowl"), game.pack);
        assertEquals(16, hunger.foodLevel());
    }

    @Test
    void cutShortThePieceGoesBackAndNothingIsEaten() {
        game.pack.add("bread");
        hunger.set(10, 0.0F);
        meal.tick(game);
        assertEquals(List.of(), game.pack, "in the hand and not in the pack");
        meal.interrupt(game);
        assertFalse(meal.isEating());
        assertFalse(game.using);
        assertEquals(List.of("bread"), game.pack);
        assertEquals(10, hunger.foodLevel());
        assertEquals("stopped eating", said.getLast());
    }

    @Test
    void cutShortInTheTickTheGameFinishedItIsEaten() {
        game.pack.add("bread");
        hunger.set(10, 0.0F);
        meal.tick(game);
        game.mealRunsOut();
        meal.interrupt(game);
        assertEquals(15, hunger.foodLevel());
        assertEquals(List.of(), game.pack);
    }

    @Test
    void withNoRoomThePieceIsDroppedOrKeptUntilThereIsSome() {
        game.pack.add("bread");
        hunger.set(10, 0.0F);
        meal.tick(game);
        game.rows = 0;
        game.refusesDrops = true;
        meal.interrupt(game);
        assertEquals(List.of("bread"), meal.keptForThePack());
        hunger.set(20, 0.0F);
        meal.tick(game);
        assertEquals(List.of("bread"), meal.keptForThePack(), "still no room");
        game.rows = 1;
        meal.tick(game);
        assertEquals(List.of("bread"), game.pack);
        assertEquals(List.of(), meal.keptForThePack());
    }

    @Test
    void aStartThatThrowsGivesThePieceBackAndRestsInTheEnd() {
        game.pack.add("bread");
        hunger.set(10, 0.0F);
        game.refusesToStart = true;
        for (int tries = 0; tries < MealTrouble.MEAL_TRIES; tries++) {
            assertThrows(IllegalStateException.class, () -> meal.tick(game));
            assertEquals(List.of("bread"), game.pack);
        }
        assertEquals(List.of("Wren could not eat: it kept going wrong. They will try again in a minute."), told);
        game.refusesToStart = false;
        meal.tick(game);
        assertFalse(meal.isEating(), "it rests");
    }
}
