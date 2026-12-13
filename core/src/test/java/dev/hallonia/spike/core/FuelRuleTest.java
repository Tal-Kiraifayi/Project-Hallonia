package dev.hallonia.spike.core;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import org.junit.jupiter.api.Test;

import dev.hallonia.spike.core.FuelRule.Fuel;

/** Expectations: FuelRule Javadoc and the fuel_rule_order check in CraftChecks (FuelOrder). */
class FuelRuleTest {
    private final FuelRule owners = FuelRule.asTheOwnerGaveIt();
    private final FuelRule refined = FuelRule.withPlanksBeforeLogs();

    @Test
    void fuelsAreBurntCharcoalThenKindlingThenPlanksThenLogs() {
        List<String> picks = new ArrayList<>();
        Set<Fuel> held = EnumSet.allOf(Fuel.class);
        while (!held.isEmpty()) {
            Fuel pick = owners.next(held).orElseThrow();
            picks.add(pick.name());
            held.remove(pick);
        }
        assertEquals(List.of("CHARCOAL", "KINDLING", "PLANKS", "LOGS"), picks);
    }

    @Test
    void holdingNoFuelGivesNoFuel() {
        assertEquals(Optional.empty(), owners.next(Set.of()));
    }

    @Test
    void charcoalIsBurntBeforeLogs() {
        assertEquals(Optional.of(Fuel.CHARCOAL), owners.next(EnumSet.of(Fuel.LOGS, Fuel.CHARCOAL)));
    }

    @Test
    void kindlingIsBurntBeforeLogsWithTheRefinementToo() {
        assertEquals(Optional.of(Fuel.KINDLING), refined.next(EnumSet.of(Fuel.LOGS, Fuel.KINDLING)));
    }

    @Test
    void planksAreBurntBeforeLogs() {
        assertEquals(Optional.of(Fuel.PLANKS), owners.next(EnumSet.of(Fuel.LOGS, Fuel.PLANKS)));
    }

    @Test
    void logsAreBurntWhenNothingCheaperIsHeld() {
        assertEquals(Optional.of(Fuel.LOGS), owners.next(EnumSet.of(Fuel.LOGS)));
    }

    @Test
    void theRuleGivesTheSameOrderWhateverTheRefinement() {
        Set<Fuel> held = EnumSet.of(Fuel.KINDLING, Fuel.PLANKS, Fuel.LOGS);
        assertEquals(owners.next(held), refined.next(held));
    }

    @Test
    void asTheOwnerGaveItALogIsBurntAsALog() {
        assertFalse(owners.makesPlanksFirst(Fuel.LOGS));
    }

    @Test
    void withTheRefinementALogIsMadeIntoPlanksFirst() {
        assertTrue(refined.makesPlanksFirst(Fuel.LOGS));
    }

    @Test
    void withTheRefinementPlanksAreBurntAsTheyAre() {
        assertFalse(refined.makesPlanksFirst(Fuel.PLANKS));
    }

    @Test
    void withTheRefinementCharcoalAndKindlingAreBurntAsTheyAre() {
        assertFalse(refined.makesPlanksFirst(Fuel.CHARCOAL));
        assertFalse(refined.makesPlanksFirst(Fuel.KINDLING));
    }
}
