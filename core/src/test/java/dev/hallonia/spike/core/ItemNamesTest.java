package dev.hallonia.spike.core;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.Set;
import org.junit.jupiter.api.Test;

/** Expectations: the names the game shows in English (Oak Planks, Wooden Pickaxe) and issue 201: no raw ids, no plural. */
class ItemNamesTest {
    @Test
    void anIdReadsAsTheGameShowsTheItem() {
        assertEquals("Oak Planks", ItemNames.name("oak_planks"));
        assertEquals("Wooden Pickaxe", ItemNames.name("wooden_pickaxe"));
        assertEquals("Stick", ItemNames.name("stick"));
    }

    @Test
    void aNamespaceIsNotRead() {
        assertEquals("Oak Log", ItemNames.name("minecraft:oak_log"));
    }

    @Test
    void aCountGoesBeforeTheNameWithAMultiplicationSignAndNoPlural() {
        assertEquals("1 \u00d7 Oak Planks", ItemNames.count(1, "oak_planks"));
        assertEquals("4 \u00d7 Oak Planks", ItemNames.count(4, "oak_planks"));
        assertEquals("4 \u00d7 Stick", ItemNames.count(4, "stick"));
    }

    @Test
    void aStockListsEachItemWithItsCountInTheOrderOfItsOwnText() {
        Stock stock = Recipes.stock("oak_planks", 3, "stick", 2);
        assertEquals("3 oak_planks, 2 stick", stock.toString());
        assertEquals("3 \u00d7 Oak Planks, 2 \u00d7 Stick", ItemNames.stock(stock));
    }

    @Test
    void anEmptyStockIsNoWords() {
        assertEquals("", ItemNames.stock(new Stock()));
    }

    @Test
    void aKindOfIngredientIsDescribedInWords() {
        assertEquals("Oak Log", ItemNames.kind(Set.of("oak_log")));
        assertEquals("planks of any kind", ItemNames.kind(Recipes.PLANKS));
        assertEquals("stripped log of any kind", ItemNames.kind(Set.of("oak_stripped_log", "birch_stripped_log")));
        assertEquals("Coal or one of 1 others", ItemNames.kind(Set.of("sugar", "coal")));
    }
}
