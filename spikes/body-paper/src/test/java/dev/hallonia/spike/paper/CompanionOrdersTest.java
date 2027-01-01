package dev.hallonia.spike.paper;

import static org.junit.jupiter.api.Assertions.assertEquals;

import dev.hallonia.spike.core.CompanionEvents;
import dev.hallonia.spike.core.loop.Escalation;
import dev.hallonia.spike.core.loop.EventDetail;
import dev.hallonia.spike.core.loop.Order;
import dev.hallonia.spike.core.loop.OrderResult;
import dev.hallonia.spike.core.loop.OrderWord;
import dev.hallonia.spike.core.loop.Outcome;
import dev.hallonia.spike.paper.workload.CompanionVoice;
import dev.hallonia.spike.paper.workload.Escalate;
import dev.hallonia.spike.paper.workload.EscalationRoute;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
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

    /** The companion as the route sees them: their name, and every line told to their owner, in the order told. */
    private record Voice(String name, List<String> told) implements CompanionVoice {
        @Override
        public void tellOwner(String line) {
            told.add(line);
        }
    }

    /** What the route did: lines to the owner, events for the AI. */
    private static final class Routed {
        final List<String> told = new ArrayList<>();
        final List<Escalation.Asked.TheAi> toTheAi = new ArrayList<>();

        /** The route as the loop runs it, an AI driving the companion or not. */
        Escalate route(boolean driven) {
            return (decision, raised) -> EscalationRoute.carryOut(new Voice("Ranger", told),
                    Escalation.whoIsAsked(decision, raised, driven), toTheAi::add);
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
    void typedWithNoAiDrivingTheCompanionTheOwnerHearsTheCannotWeighLine() {
        Routed routed = new Routed();
        assertEquals(REFUSED, CompanionOrders.notWeighed(OrderWord.HOLD, CompanionOrders.WhenRefused.TYPED, routed.route(false)));
        assertEquals(List.of(CANNOT_WEIGH_HOLD), routed.told);
        assertEquals(List.of(), routed.toTheAi);
    }

    @Test
    void typedWithAnAiDrivingTheCompanionTheAiGetsNoRowMatchesAndTheOwnerIsToldNothing() {
        Routed routed = new Routed();
        assertEquals(REFUSED, CompanionOrders.notWeighed(OrderWord.HOLD, CompanionOrders.WhenRefused.TYPED, routed.route(true)));
        assertEquals(List.of(), routed.told);
        assertEquals(List.of(new Escalation.Asked.TheAi(new EventDetail.NoRowMatches("new_order"),
                        new Escalation.Asked.TheOwner("hold"))),
                routed.toTheAi);
    }

    /** HAL-DEF-34: with the body refused by the server, the typed word is answered with that, no wrong reason. */
    @Test
    void typedWhileTheServerRefusesTheBodyTheOwnerHearsThatAndNotTooFarAwayOrNoGround() {
        List<String> told = new ArrayList<>();
        CompanionVoice refused = new CompanionVoice() {
            @Override
            public String name() {
                return "Ranger";
            }

            @Override
            public void tellOwner(String line) {
                told.add(line);
            }

            @Override
            public String unlessRefused(String line) {
                return "refused";
            }
        };
        CompanionOrders.WhenRefused.TYPED.unloaded(refused);
        CompanionOrders.WhenRefused.TYPED.notArrived(refused);
        assertEquals(List.of("refused", "refused"), told);
    }

    /** Contract N8: a refusal of the AI's order tells the owner nothing; the AI reads it in the answer, and nothing is raised. */
    @Test
    void fromTheAiTheOwnerIsToldNothingNothingIsRaisedAndTheWordIsRefused() {
        for (boolean driven : new boolean[] {true, false}) {
            Routed routed = new Routed();
            OrderResult result = CompanionOrders.notWeighed(OrderWord.GATHER, CompanionOrders.WhenRefused.AI_ORDER,
                    routed.route(driven));
            assertEquals(REFUSED, result);
            assertEquals(List.of(), routed.told);
            assertEquals(List.of(), routed.toTheAi);
        }
    }

    /** What the owner hears once a gather order is taken on names the companion by the name it is given, whatever it is. */
    @Test
    void theWillGatherLinesCarryTheNameGiven() {
        Order wood = Order.checked(OrderWord.GATHER, Map.of("kind", "wood", "count", 8L)).orElseThrow();
        Order crops = Order.checked(OrderWord.GATHER, Map.of("kind", "crops", "count", 4L)).orElseThrow();
        assertEquals("Wren will gather 8 logs from trees within 16 blocks of you. They take only a tree they can take whole,"
                + " and replant it. /companion follow brings them back to you and sets the job aside until /companion resume.",
                CompanionOrders.willGatherLine("Wren", wood));
        assertEquals("Wren will harvest 4 ripe plants within 16 blocks of you. They plant each one again. /companion follow"
                + " brings them back to you and sets the job aside until /companion resume.",
                CompanionOrders.willGatherLine("Wren", crops));
    }

    @Test
    void theWillGatherLineCountsItsLogs() {
        assertEquals("Wren will gather 1 log from trees within 16 blocks of you.", firstSentence("wood", 1));
        assertEquals("Wren will gather 2 logs from trees within 16 blocks of you.", firstSentence("wood", 2));
    }

    @Test
    void theWillHarvestLineCountsItsPlants() {
        assertEquals("Wren will harvest 1 ripe plant within 16 blocks of you.", firstSentence("crops", 1));
        assertEquals("Wren will harvest 2 ripe plants within 16 blocks of you.", firstSentence("crops", 2));
    }

    /** What the owner hears of a gather order, up to its first full stop. */
    private static String firstSentence(String kind, long count) {
        Order order = Order.checked(OrderWord.GATHER, Map.of("kind", kind, "count", count)).orElseThrow();
        String line = CompanionOrders.willGatherLine("Wren", order);
        return line.substring(0, line.indexOf('.') + 1);
    }
}
