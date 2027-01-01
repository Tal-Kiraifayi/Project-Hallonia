package dev.hallonia.spike.paper.errand;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.hallonia.spike.core.loop.EventDetail.ReasonCode;
import java.util.Map;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

/**
 * The one table of stop reasons, one test per ending of each errand. Expected codes: the loop contract, section 2
 * ({@code goal_finished}: "count reached, and the early stops (pack full, nothing in reach, owner too far)"), and for
 * crafting and smelting the Epic 0 design, S0.2.3: success {@code count_reached}, no room in the pack {@code pack_full},
 * no crafting table or furnace within reach {@code nothing_in_reach}, everything else, a missing ingredient included,
 * {@code other}. An ending added later has no expected code here, so its test fails until one is written down.
 */
class StopReasonsTest {
    private static final Map<GatherWood.Stop, ReasonCode> WOOD = Map.of(
            GatherWood.Stop.COUNT_REACHED, ReasonCode.COUNT_REACHED,
            GatherWood.Stop.PACK_FULL, ReasonCode.PACK_FULL,
            GatherWood.Stop.NO_TREE, ReasonCode.NOTHING_IN_REACH,
            GatherWood.Stop.OWNER_FAR, ReasonCode.OWNER_FAR,
            GatherWood.Stop.OWNER_AWAY, ReasonCode.OWNER_FAR,
            GatherWood.Stop.PROTECTED_PLACE, ReasonCode.OTHER);
    private static final Map<HarvestCrops.Stop, ReasonCode> CROPS = Map.of(
            HarvestCrops.Stop.COUNT_REACHED, ReasonCode.COUNT_REACHED,
            HarvestCrops.Stop.PACK_FULL, ReasonCode.PACK_FULL,
            HarvestCrops.Stop.NO_CROP, ReasonCode.NOTHING_IN_REACH,
            HarvestCrops.Stop.OWNER_FAR, ReasonCode.OWNER_FAR,
            HarvestCrops.Stop.OWNER_AWAY, ReasonCode.OWNER_FAR,
            HarvestCrops.Stop.PROTECTED_PLACE, ReasonCode.OTHER);
    private static final Map<CraftErrand.Ending, ReasonCode> CRAFT = Map.of(
            CraftErrand.Ending.CRAFTED, ReasonCode.COUNT_REACHED,
            CraftErrand.Ending.CANNOT_PLAN, ReasonCode.OTHER,
            CraftErrand.Ending.GAME_MAKES_NOTHING, ReasonCode.OTHER,
            CraftErrand.Ending.INGREDIENT_GONE, ReasonCode.OTHER,
            CraftErrand.Ending.NO_ROOM, ReasonCode.PACK_FULL,
            CraftErrand.Ending.NO_TABLE_IN_REACH, ReasonCode.NOTHING_IN_REACH,
            CraftErrand.Ending.TABLE_GONE, ReasonCode.OTHER,
            CraftErrand.Ending.NO_WAY_TO_TABLE, ReasonCode.OTHER,
            CraftErrand.Ending.PROTECTED_PLACE, ReasonCode.OTHER);
    private static final Map<SmeltErrand.Ending, ReasonCode> SMELT = Map.of(
            SmeltErrand.Ending.SMELTED, ReasonCode.COUNT_REACHED,
            SmeltErrand.Ending.NOTHING_SMELTS_INTO_IT, ReasonCode.OTHER,
            SmeltErrand.Ending.NOTHING_TO_SMELT, ReasonCode.OTHER,
            SmeltErrand.Ending.NO_FURNACE_IN_REACH, ReasonCode.NOTHING_IN_REACH,
            SmeltErrand.Ending.FURNACE_GONE, ReasonCode.OTHER,
            SmeltErrand.Ending.NO_WAY_TO_FURNACE, ReasonCode.OTHER,
            SmeltErrand.Ending.FURNACE_IN_USE, ReasonCode.OTHER,
            SmeltErrand.Ending.PROTECTED_PLACE, ReasonCode.OTHER,
            SmeltErrand.Ending.NO_ROOM, ReasonCode.PACK_FULL,
            SmeltErrand.Ending.NO_FUEL, ReasonCode.OTHER);

    @ParameterizedTest
    @EnumSource(GatherWood.Stop.class)
    void gatherWood(GatherWood.Stop stop) {
        assertTrue(WOOD.containsKey(stop), stop + " has no expected code written down");
        assertEquals(WOOD.get(stop), StopReasons.of(stop));
    }

    @ParameterizedTest
    @EnumSource(HarvestCrops.Stop.class)
    void harvestCrops(HarvestCrops.Stop stop) {
        assertTrue(CROPS.containsKey(stop), stop + " has no expected code written down");
        assertEquals(CROPS.get(stop), StopReasons.of(stop));
    }

    @ParameterizedTest
    @EnumSource(CraftErrand.Ending.class)
    void craft(CraftErrand.Ending ending) {
        assertTrue(CRAFT.containsKey(ending), ending + " has no expected code written down");
        assertEquals(CRAFT.get(ending), StopReasons.of(ending));
    }

    @ParameterizedTest
    @EnumSource(SmeltErrand.Ending.class)
    void smelt(SmeltErrand.Ending ending) {
        assertTrue(SMELT.containsKey(ending), ending + " has no expected code written down");
        assertEquals(SMELT.get(ending), StopReasons.of(ending));
    }
}
