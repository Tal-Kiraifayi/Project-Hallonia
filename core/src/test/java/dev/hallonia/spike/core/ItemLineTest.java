package dev.hallonia.spike.core;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;

/** Expectations: issue 201. An item stays its game id, for the platform to name; a count goes before it with no plural. */
class ItemLineTest {
    @Test
    void aCountIsTheNumberASignAndTheItemWithNoPlural() {
        assertEquals(List.of(new ItemLine.Text("4 \u00d7 "), new ItemLine.Item("oak_planks")),
                ItemLine.of("").count(4, "oak_planks").parts());
        assertEquals(List.of(new ItemLine.Text("1 \u00d7 "), new ItemLine.Item("stick")),
                ItemLine.of("").count(1, "stick").parts());
    }

    @Test
    void wordsAndItemsKeepTheirOrder() {
        ItemLine line = ItemLine.of("crafted ").count(4, "stick").then(" from ").count(2, "oak_planks");
        assertEquals(List.of(new ItemLine.Text("crafted "), new ItemLine.Text("4 \u00d7 "), new ItemLine.Item("stick"),
                new ItemLine.Text(" from "), new ItemLine.Text("2 \u00d7 "), new ItemLine.Item("oak_planks")), line.parts());
    }

    @Test
    void aStockListsEachItemWithItsCountInTheOrderOfItsOwnText() {
        Stock stock = Recipes.stock("oak_planks", 3, "stick", 2);
        assertEquals("3 oak_planks, 2 stick", stock.toString());
        assertEquals(List.of(new ItemLine.Text("3 \u00d7 "), new ItemLine.Item("oak_planks"), new ItemLine.Text(", "),
                new ItemLine.Text("2 \u00d7 "), new ItemLine.Item("stick")), ItemLine.of("").stock(stock).parts());
    }

    @Test
    void anEmptyStockAddsNothing() {
        assertEquals(List.of(), ItemLine.of("").stock(new Stock()).parts());
    }

    @Test
    void aKindIsTheItemOrWhatItsIdsShareInWords() {
        assertEquals(List.of(new ItemLine.Item("oak_log")), ItemLine.of("").kind(Set.of("oak_log")).parts());
        assertEquals(List.of(new ItemLine.Text("planks of any kind")), ItemLine.of("").kind(Recipes.PLANKS).parts());
        assertEquals(List.of(new ItemLine.Item("coal"), new ItemLine.Text(" or one other")),
                ItemLine.of("").kind(Set.of("sugar", "coal")).parts());
        assertEquals(List.of(new ItemLine.Item("coal"), new ItemLine.Text(" or one of 2 others")),
                ItemLine.of("").kind(Set.of("sugar", "coal", "stick")).parts());
    }
}
