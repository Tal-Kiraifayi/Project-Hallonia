package dev.hallonia.spike.paper;

import static org.junit.jupiter.api.Assertions.assertEquals;

import dev.hallonia.spike.core.RequestList;
import dev.hallonia.spike.core.Stock;
import java.util.List;
import org.junit.jupiter.api.Test;

/** The request screen's tooltips, written out in full. A tooltip is a block of its own, so it names the companion. */
class RequestMenuTest {
    @Test
    void aLineFromThePackNamesWhosePack() {
        RequestList.Offer planks = new RequestList.Offer("oak_planks", 4, false, false, stock("oak_log", 1), new Stock());
        assertEquals(List.of("Uses from Ranger's pack: 1 oak_log", "Choose this line to ask for it"),
                RequestMenu.tooltip(planks));
    }

    @Test
    void aSmeltLineNamesWhoHoldsWhatIsSmelted() {
        RequestList.Offer charcoal = new RequestList.Offer("charcoal", 2, true, false, stock("oak_log", 2), new Stock());
        assertEquals(List.of("Smelts all Ranger holds: 2 oak_log", "Choose this line to ask for it", "In a furnace within 8 blocks"),
                RequestMenu.tooltip(charcoal));
    }

    @Test
    void aLineWithTheOwnersItemsNamesWhosePackAddsTheRest() {
        RequestList.Offer eye = new RequestList.Offer("fermented_spider_eye", 1, false, false, stock("sugar", 1),
                stock("spider_eye", 1));
        assertEquals(List.of("Needs from you: 1 spider_eye", "Adds from Ranger's pack: 1 sugar",
                "Choose this line, then click the result to hand them over"), RequestMenu.tooltip(eye));
    }

    private static Stock stock(String id, int count) {
        Stock stock = new Stock();
        stock.add(id, count);
        return stock;
    }
}
