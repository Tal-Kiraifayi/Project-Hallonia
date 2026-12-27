package dev.hallonia.spike.paper;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.hallonia.spike.core.RequestList;
import dev.hallonia.spike.core.Stock;
import java.util.List;
import org.junit.jupiter.api.Test;

/** The request screen's tooltips, written out in full. A tooltip is a block of its own, so it names the companion. */
class RequestMenuTest {
    @Test
    void aLineFromThePackNamesWhosePack() {
        RequestList.Offer planks = new RequestList.Offer("oak_planks", 4, false, false, stock("oak_log", 1), new Stock());
        assertEquals(List.of("Uses from Ranger's pack: 1 \u00d7 Oak Log", "Choose this line to ask for it"),
                RequestMenu.tooltip("Ranger", planks));
    }

    @Test
    void aSmeltLineNamesWhoHoldsWhatIsSmelted() {
        RequestList.Offer charcoal = new RequestList.Offer("charcoal", 2, true, false, stock("oak_log", 2), new Stock());
        assertEquals(List.of("Smelts all Ranger holds: 2 \u00d7 Oak Log", "Choose this line to ask for it", "In a furnace within 8 blocks"),
                RequestMenu.tooltip("Ranger", charcoal));
    }

    @Test
    void aLineWithTheOwnersItemsNamesWhosePackAddsTheRest() {
        RequestList.Offer eye = new RequestList.Offer("fermented_spider_eye", 1, false, false, stock("sugar", 1),
                stock("spider_eye", 1));
        assertEquals(List.of("Needs from you: 1 \u00d7 Spider Eye", "Adds from Ranger's pack: 1 \u00d7 Sugar",
                "Choose this line, then click the result to hand them over"), RequestMenu.tooltip("Ranger", eye));
    }

    /** Each tooltip that names whose pack it uses names the companion by the name it is given, whatever it is. */
    @Test
    void eachLineNamesTheCompanionByTheNameGiven() {
        RequestList.Offer planks = new RequestList.Offer("oak_planks", 4, false, false, stock("oak_log", 1), new Stock());
        RequestList.Offer charcoal = new RequestList.Offer("charcoal", 2, true, false, stock("oak_log", 2), new Stock());
        RequestList.Offer eye = new RequestList.Offer("fermented_spider_eye", 1, false, false, stock("sugar", 1),
                stock("spider_eye", 1));
        assertEquals("Uses from Wren's pack: 1 \u00d7 Oak Log", RequestMenu.tooltip("Wren", planks).getFirst());
        assertEquals("Smelts all Wren holds: 2 \u00d7 Oak Log", RequestMenu.tooltip("Wren", charcoal).getFirst());
        assertEquals("Adds from Wren's pack: 1 \u00d7 Sugar", RequestMenu.tooltip("Wren", eye).get(1));
    }

    /**
     * RequestMenu.java:36-37, "A trade line shows at most two kinds of ingredient. A recipe with more shows its two
     * largest, and the result's tooltip lists all of them." Catches a tooltip cut to the two kinds the line shows: the
     * least of the three kinds is the one that would go.
     */
    @Test
    void aTooltipListsEveryKindOfIngredientNotOnlyTheTwoLargest() {
        Stock three = stock("oak_planks", 3);
        three.add("stick", 2);
        three.add("coal", 1);
        RequestList.Offer offer = new RequestList.Offer("torch", 4, false, false, three, new Stock());

        String uses = RequestMenu.tooltip("Ranger", offer).getFirst();

        assertTrue(uses.contains("3 \u00d7 Oak Planks"), uses);
        assertTrue(uses.contains("2 \u00d7 Stick"), uses);
        assertTrue(uses.contains("1 \u00d7 Coal"), uses);
    }

    private static Stock stock(String id, int count) {
        Stock stock = new Stock();
        stock.add(id, count);
        return stock;
    }
}
