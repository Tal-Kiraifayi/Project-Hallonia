package dev.hallonia.spike.core;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;

/** Expectations: Stock Javadoc, and the stock strings in CraftChecks ("1 oak_log, 8 oak_planks"). */
class StockTest {
    @Test
    void aNewStockIsEmpty() {
        assertTrue(new Stock().isEmpty());
    }

    @Test
    void anItemNotHeldCountsZero() {
        assertEquals(0, new Stock().count("oak_log"));
    }

    @Test
    void addingTwiceSumsTheCount() {
        Stock stock = new Stock();
        stock.add("oak_log", 2);
        stock.add("oak_log", 3);
        assertEquals(5, stock.count("oak_log"));
    }

    @Test
    void addingZeroHoldsNothing() {
        Stock stock = new Stock();
        stock.add("oak_log", 0);
        assertTrue(stock.isEmpty());
    }

    @Test
    void addingANegativeAmountHoldsNothing() {
        Stock stock = new Stock();
        stock.add("oak_log", -3);
        assertTrue(stock.isEmpty());
    }

    @Test
    void addingANegativeAmountLeavesWhatWasHeld() {
        Stock stock = Recipes.stock("oak_log", 2);
        stock.add("oak_log", -1);
        assertEquals(2, stock.count("oak_log"));
    }

    @Test
    void totalIsTheSumOverAllItems() {
        assertEquals(5, Recipes.stock("oak_log", 2, "stick", 3).total());
    }

    @Test
    void idsAreAlphabetical() {
        assertEquals(List.of("oak_log", "stick", "torch"), List.copyOf(Recipes.stock("torch", 1, "oak_log", 1, "stick", 1).ids()));
    }

    @Test
    void takeGivesWhatWasWantedWhenEnoughIsHeld() {
        Stock stock = Recipes.stock("oak_log", 5);
        assertEquals(3, stock.take("oak_log", 3));
    }

    @Test
    void takeLeavesTheRest() {
        Stock stock = Recipes.stock("oak_log", 5);
        stock.take("oak_log", 3);
        assertEquals(2, stock.count("oak_log"));
    }

    @Test
    void takeGivesOnlyWhatIsHeldWhenTooLittleIs() {
        Stock stock = Recipes.stock("oak_log", 2);
        assertEquals(2, stock.take("oak_log", 5));
    }

    @Test
    void takingEverythingRemovesTheItem() {
        Stock stock = Recipes.stock("oak_log", 2);
        stock.take("oak_log", 2);
        assertFalse(stock.ids().contains("oak_log"));
    }

    @Test
    void takingFromAnItemNotHeldGivesNothing() {
        assertEquals(0, new Stock().take("oak_log", 4));
    }

    @Test
    void takingZeroLeavesTheStockAsItWas() {
        Stock stock = Recipes.stock("oak_log", 2);
        stock.take("oak_log", 0);
        assertEquals("2 oak_log", stock.toString());
    }

    @Test
    void takeAnyTakesInAlphabeticalOrder() {
        Stock stock = Recipes.stock("spruce_planks", 2, "oak_planks", 2);
        Stock into = new Stock();
        stock.takeAny(Recipes.PLANKS, 3, into);
        assertEquals("2 oak_planks, 1 spruce_planks", into.toString());
    }

    @Test
    void takeAnyReturnsHowManyItTook() {
        Stock stock = Recipes.stock("spruce_planks", 2, "oak_planks", 2);
        assertEquals(3, stock.takeAny(Recipes.PLANKS, 3, new Stock()));
    }

    @Test
    void takeAnyTakesOnlyWhatIsHeld() {
        Stock stock = Recipes.stock("oak_planks", 2);
        assertEquals(2, stock.takeAny(Recipes.PLANKS, 5, new Stock()));
    }

    @Test
    void takeAnyLeavesWhatIsNotAcceptable() {
        Stock stock = Recipes.stock("oak_planks", 2, "cobblestone", 9);
        stock.takeAny(Recipes.PLANKS, 5, new Stock());
        assertEquals("9 cobblestone", stock.toString());
    }

    @Test
    void takeAnyFromAnEmptyStockTakesNothing() {
        assertEquals(0, new Stock().takeAny(Recipes.PLANKS, 5, new Stock()));
    }

    /** Stock.java:60-61: takeAny "adds what it took to {@code into}", not replaces what is already there. */
    @Test
    void takeAnyAddsToWhatTheDestinationAlreadyHolds() {
        Stock source = Recipes.stock("oak_planks", 2);
        Stock into = Recipes.stock("oak_planks", 3);
        assertEquals(1, source.takeAny(Set.of("oak_planks"), 1, into));
        assertEquals(1, source.count("oak_planks"));
        assertEquals(4, into.count("oak_planks"));
    }

    @Test
    void takeAnyOfNothingAcceptableTakesNothing() {
        assertEquals(0, Recipes.stock("oak_planks", 2).takeAny(Set.of(), 5, new Stock()));
    }

    @Test
    void addAllAddsEveryItemOfTheOther() {
        Stock stock = Recipes.stock("oak_log", 1);
        stock.addAll(Recipes.stock("oak_log", 2, "stick", 4));
        assertEquals("3 oak_log, 4 stick", stock.toString());
    }

    @Test
    void aCopyHoldsTheSame() {
        assertEquals("2 oak_log, 1 stick", Recipes.stock("oak_log", 2, "stick", 1).copy().toString());
    }

    @Test
    void changingACopyDoesNotChangeTheOriginal() {
        Stock original = Recipes.stock("oak_log", 2);
        original.copy().take("oak_log", 2);
        assertEquals(2, original.count("oak_log"));
    }

    @Test
    void toStringListsCountThenIdInAlphabeticalOrder() {
        assertEquals("1 oak_log, 8 oak_planks", Recipes.stock("oak_planks", 8, "oak_log", 1).toString());
    }

    @Test
    void toStringOfAnEmptyStockIsEmpty() {
        assertEquals("", new Stock().toString());
    }
}
