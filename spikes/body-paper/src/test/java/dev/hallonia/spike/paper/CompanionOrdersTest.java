package dev.hallonia.spike.paper;

import static org.junit.jupiter.api.Assertions.assertEquals;

import dev.hallonia.spike.core.loop.OrderResult;
import dev.hallonia.spike.core.loop.OrderWord;
import dev.hallonia.spike.core.loop.Outcome;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * The entry point when the triage table does not weigh a word it has a row for (E-06 row 1 answers other than "use the
 * triage table"; no row of play reaches it today): the order is refused as a word the companion cannot take, and who is
 * told what follows who gave it. Expected lines are written out in full, from the typed command's line before S0.2.2.
 */
class CompanionOrdersTest {
    private static final String CANNOT_WEIGH_HOLD =
            "Ranger does not know how urgent or important \"hold\" is against their other work, so they have done nothing about it.";

    @Test
    void typedTheOwnerHearsTheCannotWeighLineAndTheWordIsRefused() {
        List<String> told = new ArrayList<>();
        OrderResult result = CompanionOrders.notWeighed(OrderWord.HOLD, CompanionOrders.WhenRefused.TYPED, told::add);
        assertEquals(new OrderResult(Outcome.REFUSED_UNKNOWN_WORD, List.of(), List.of()), result);
        assertEquals(List.of(CANNOT_WEIGH_HOLD), told);
    }

    /** Contract N8: a refusal of the AI's order tells the owner nothing; the AI reads it in the answer. */
    @Test
    void fromTheAiTheOwnerIsToldNothingAndTheWordIsRefused() {
        List<String> told = new ArrayList<>();
        OrderResult result = CompanionOrders.notWeighed(OrderWord.GATHER, CompanionOrders.WhenRefused.AI_ORDER, told::add);
        assertEquals(new OrderResult(Outcome.REFUSED_UNKNOWN_WORD, List.of(), List.of()), result);
        assertEquals(List.of(), told);
    }
}
