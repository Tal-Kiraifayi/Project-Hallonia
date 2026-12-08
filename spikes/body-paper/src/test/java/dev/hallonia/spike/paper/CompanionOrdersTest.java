package dev.hallonia.spike.paper;

import static org.junit.jupiter.api.Assertions.assertEquals;

import dev.hallonia.spike.core.CompanionEvents;
import dev.hallonia.spike.core.loop.Escalation;
import dev.hallonia.spike.core.loop.EventDetail;
import dev.hallonia.spike.core.loop.OrderResult;
import dev.hallonia.spike.core.loop.OrderWord;
import dev.hallonia.spike.core.loop.Outcome;
import dev.hallonia.spike.core.loop.Snapshot;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * The entry point when the triage table does not weigh a word it has a row for (E-06 row 1 answers other than "use the
 * triage table"; no row of play reaches it today): the order is refused as a word the companion cannot take, and who is
 * told what follows who gave it. Typed, it is E-06 row 14, escalated through the one route: with no AI attached the
 * owner hears the line the typed command gave before S0.2.2, written out in full here; with an AI attached the AI gets
 * {@code no_row_matches} and the owner is told nothing (the Epic 0 design, S0.2.3). The AI's own word raises nothing.
 */
class CompanionOrdersTest {
    private static final String CANNOT_WEIGH_HOLD =
            "Ranger does not know how urgent or important \"hold\" is against their other work, so they have done nothing about it.";
    private static final OrderResult REFUSED = new OrderResult(Outcome.REFUSED_UNKNOWN_WORD, List.of(), List.of());

    /** What the route did: lines to the owner, lines to the server's log, events for the AI. */
    private static final class Routed {
        final List<String> told = new ArrayList<>();
        final List<String> logged = new ArrayList<>();
        final List<EventDetail> toTheAi = new ArrayList<>();

        /** The route as the loop runs it for a companion who is here, an AI attached or not. */
        Escalate route(boolean attached) {
            return (decision, raised) -> EscalationRoute.carryOut(
                    Escalation.whoIsAsked(decision, raised, Snapshot.State.ALIVE, attached), told::add, logged::add, toTheAi::add);
        }
    }

    @Test
    void typedItIsEscalatedAsRow14WithTheWordAndRefused() {
        List<String> escalated = new ArrayList<>();
        OrderResult result = CompanionOrders.notWeighed(OrderWord.HOLD, CompanionOrders.WhenRefused.TYPED,
                (decision, raised) -> escalated.add(decision + " " + raised));
        assertEquals(REFUSED, result);
        assertEquals(List.of(CompanionEvents.Decision.NO_ROW + " " + new Escalation.Raised.TypedOrder("hold")), escalated);
    }

    @Test
    void typedWithNoAiAttachedTheOwnerHearsTheCannotWeighLine() {
        Routed routed = new Routed();
        assertEquals(REFUSED, CompanionOrders.notWeighed(OrderWord.HOLD, CompanionOrders.WhenRefused.TYPED, routed.route(false)));
        assertEquals(List.of(CANNOT_WEIGH_HOLD), routed.told);
        assertEquals(List.of(), routed.toTheAi);
    }

    @Test
    void typedWithAnAiAttachedTheAiGetsNoRowMatchesAndTheOwnerIsToldNothing() {
        Routed routed = new Routed();
        assertEquals(REFUSED, CompanionOrders.notWeighed(OrderWord.HOLD, CompanionOrders.WhenRefused.TYPED, routed.route(true)));
        assertEquals(List.of(), routed.told);
        assertEquals(List.of(new EventDetail.NoRowMatches("new_order")), routed.toTheAi);
    }

    /** Contract N8: a refusal of the AI's order tells the owner nothing; the AI reads it in the answer, and nothing is raised. */
    @Test
    void fromTheAiTheOwnerIsToldNothingNothingIsRaisedAndTheWordIsRefused() {
        for (boolean attached : new boolean[] {true, false}) {
            Routed routed = new Routed();
            OrderResult result = CompanionOrders.notWeighed(OrderWord.GATHER, CompanionOrders.WhenRefused.AI_ORDER,
                    routed.route(attached));
            assertEquals(REFUSED, result);
            assertEquals(List.of(), routed.told);
            assertEquals(List.of(), routed.toTheAi);
        }
    }
}
