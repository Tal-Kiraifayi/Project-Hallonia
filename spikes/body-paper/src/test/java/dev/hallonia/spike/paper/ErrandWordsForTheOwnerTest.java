package dev.hallonia.spike.paper;

import static org.junit.jupiter.api.Assertions.assertEquals;

import dev.hallonia.spike.core.FuelRule;
import org.junit.jupiter.api.Test;

/**
 * Issue 201: what the owner is told a craft or a smelt is doing names items as the game shows them, with the count
 * before the name; what an AI app reads ({@link Errand#doing()}) keeps the ids. The recipe book is not read when an
 * errand is made, so none is given here.
 */
class ErrandWordsForTheOwnerTest {
    @Test
    void aCraftIsToldToTheOwnerByItemName() {
        CraftErrand errand = new CraftErrand("oak_planks", 4, null);
        assertEquals("crafting 4 \u00d7 Oak Planks", errand.doingForOwner());
        assertEquals("crafting 4 oak_planks", errand.doing());
    }

    @Test
    void aSmeltIsToldToTheOwnerByItemName() {
        SmeltErrand some = new SmeltErrand("iron_ingot", 3, null, FuelRule.withPlanksBeforeLogs());
        SmeltErrand all = new SmeltErrand("iron_ingot", SmeltErrand.ALL, null, FuelRule.withPlanksBeforeLogs());
        assertEquals("smelting 3 \u00d7 Iron Ingot", some.doingForOwner());
        assertEquals("smelting Iron Ingot", all.doingForOwner());
        assertEquals("smelting 3 iron_ingot", some.doing());
    }

    @Test
    void anErrandWithNoItemInItIsToldAsItIs() {
        assertEquals("gathering wood", new GatherWood(5).doingForOwner());
    }
}
