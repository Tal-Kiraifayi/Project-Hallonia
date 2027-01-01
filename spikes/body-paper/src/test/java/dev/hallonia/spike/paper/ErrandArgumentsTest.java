package dev.hallonia.spike.paper;

import static org.junit.jupiter.api.Assertions.assertEquals;

import dev.hallonia.spike.core.CompanionEvents;
import dev.hallonia.spike.core.FuelRule;
import dev.hallonia.spike.core.loop.Escalation;
import dev.hallonia.spike.core.loop.Order;
import dev.hallonia.spike.core.loop.OrderWord;
import dev.hallonia.spike.paper.errand.CraftErrand;
import dev.hallonia.spike.paper.errand.GatherWood;
import dev.hallonia.spike.paper.errand.HarvestCrops;
import dev.hallonia.spike.paper.errand.SmeltErrand;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

/**
 * What each errand gives the decision log's {@code order_typed} line as its arguments (loop contract, section 5), in
 * the order the line writes them. The recipe book is not read when an errand is made, so none is given here.
 */
class ErrandArgumentsTest {
    @Test
    void gatherWoodGivesItsKindAndCount() {
        assertEquals(List.of("kind", "count"), List.copyOf(new GatherWood(5).arguments().keySet()));
        assertEquals(Map.of("kind", "wood", "count", 5), new GatherWood(5).arguments());
    }

    @Test
    void harvestCropsGivesItsKindAndCount() {
        assertEquals(List.of("kind", "count"), List.copyOf(new HarvestCrops(7).arguments().keySet()));
        assertEquals(Map.of("kind", "crops", "count", 7), new HarvestCrops(7).arguments());
    }

    @Test
    void aTypedGatherOrderGivesTheErrandItsKindAndCount() {
        Order wood = new Order(OrderWord.GATHER, Order.Kind.WOOD, 256);
        Order crops = new Order(OrderWord.GATHER, Order.Kind.CROPS, Order.DEFAULT_COUNT);
        assertEquals(Map.of("kind", "wood", "count", 256), CompanionOrders.gatherErrand(wood).arguments());
        assertEquals(Map.of("kind", "crops", "count", 8), CompanionOrders.gatherErrand(crops).arguments());
    }

    @Test
    void craftGivesItsItemAndCount() {
        CraftErrand errand = new CraftErrand("oak_planks", 4, null);
        assertEquals(List.of("item", "count"), List.copyOf(errand.arguments().keySet()));
        assertEquals(Map.of("item", "oak_planks", "count", 4), errand.arguments());
    }

    @Test
    void smeltGivesItsItemAndCount() {
        SmeltErrand errand = new SmeltErrand("iron_ingot", 3, null, FuelRule.withPlanksBeforeLogs());
        assertEquals(List.of("item", "count"), List.copyOf(errand.arguments().keySet()));
        assertEquals(Map.of("item", "iron_ingot", "count", 3), errand.arguments());
    }

    @Test
    void smeltOfEverythingGivesNoCount() {
        SmeltErrand errand = new SmeltErrand("iron_ingot", SmeltErrand.ALL, null, FuelRule.withPlanksBeforeLogs());
        assertEquals(Map.of("item", "iron_ingot"), errand.arguments());
    }

    @Test
    void anOrderTheTableCannotWeighIsEscalatedAsRow14WithItsWord() {
        List<Object> escalated = new ArrayList<>();
        DemoCompanion.escalateUnweighed("craft", (decision, raised) -> escalated.addAll(List.of(decision, raised)));
        assertEquals(List.of(CompanionEvents.Decision.NO_ROW, new Escalation.Raised.TypedOrder("craft")), escalated);
    }
}
