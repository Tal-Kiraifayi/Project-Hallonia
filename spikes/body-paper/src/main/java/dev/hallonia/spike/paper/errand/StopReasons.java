package dev.hallonia.spike.paper.errand;

import dev.hallonia.spike.core.loop.EventDetail.ReasonCode;

/**
 * The one table of stop reasons: each way an errand ends by its own tick, keyed on the errand's own enum of endings,
 * and the code a {@code goal_finished} event carries for it (the loop contract, section 2: {@code count_reached},
 * {@code pack_full}, {@code nothing_in_reach}, {@code owner_far}, or {@code other} for any ending the four do not name).
 * Each switch names every constant, so an ending added later does not build until it is mapped here, and its unit test
 * fails until its expected code is written down.
 *
 * <p>Crafting and smelting: success is {@code count_reached}; no room in the pack is {@code pack_full}; no crafting
 * table or furnace within reach is {@code nothing_in_reach}; everything else, a missing ingredient included, is
 * {@code other} (the Epic 0 design, S0.2.3: what they lack is in their pack, not out in the world).
 */
final class StopReasons {
    private StopReasons() {
    }

    static ReasonCode of(GatherWood.Stop stop) {
        return switch (stop) {
            case COUNT_REACHED -> ReasonCode.COUNT_REACHED;
            case PACK_FULL -> ReasonCode.PACK_FULL;
            case NO_TREE -> ReasonCode.NOTHING_IN_REACH;
            case OWNER_FAR, OWNER_AWAY -> ReasonCode.OWNER_FAR;
            case PROTECTED_PLACE -> ReasonCode.OTHER;
        };
    }

    static ReasonCode of(HarvestCrops.Stop stop) {
        return switch (stop) {
            case COUNT_REACHED -> ReasonCode.COUNT_REACHED;
            case PACK_FULL -> ReasonCode.PACK_FULL;
            case NO_CROP -> ReasonCode.NOTHING_IN_REACH;
            case OWNER_FAR, OWNER_AWAY -> ReasonCode.OWNER_FAR;
            case PROTECTED_PLACE -> ReasonCode.OTHER;
        };
    }

    static ReasonCode of(CraftErrand.Ending ending) {
        return switch (ending) {
            case CRAFTED -> ReasonCode.COUNT_REACHED;
            case NO_ROOM -> ReasonCode.PACK_FULL;
            case NO_TABLE_IN_REACH -> ReasonCode.NOTHING_IN_REACH;
            case CANNOT_PLAN, GAME_MAKES_NOTHING, INGREDIENT_GONE, TABLE_GONE, NO_WAY_TO_TABLE,
                    PROTECTED_PLACE -> ReasonCode.OTHER;
        };
    }

    static ReasonCode of(SmeltErrand.Ending ending) {
        return switch (ending) {
            case SMELTED -> ReasonCode.COUNT_REACHED;
            case NO_ROOM -> ReasonCode.PACK_FULL;
            case NO_FURNACE_IN_REACH -> ReasonCode.NOTHING_IN_REACH;
            case NOTHING_SMELTS_INTO_IT, NOTHING_TO_SMELT, FURNACE_GONE, NO_WAY_TO_FURNACE, FURNACE_IN_USE, NO_FUEL,
                    PROTECTED_PLACE -> ReasonCode.OTHER;
        };
    }
}
