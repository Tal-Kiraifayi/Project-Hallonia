package dev.hallonia.spike.paper;

import static org.junit.jupiter.api.Assertions.assertEquals;

import dev.hallonia.spike.core.loop.Escalation.Asked;
import dev.hallonia.spike.core.loop.EventDetail;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * Carrying out who is asked: each answer of the core's routing does one thing and nothing else. The owner's line is the
 * one an order the triage table cannot weigh has always had (written out in full).
 */
class EscalationRouteTest {
    private final List<String> told = new ArrayList<>();
    private final List<EventDetail> toTheAi = new ArrayList<>();

    private void carryOut(Asked asked) {
        EscalationRoute.carryOut("Ranger", asked, told::add, toTheAi::add);
    }

    @Test
    void theAiGetsItsEventAndNobodyElseHearsOfIt() {
        carryOut(new Asked.TheAi(new EventDetail.Timer()));
        assertEquals(List.of(new EventDetail.Timer()), toTheAi);
        assertEquals(List.of(), told);
    }

    @Test
    void theOwnerHearsTheCannotWeighLineForTheWord() {
        carryOut(new Asked.TheOwner("craft"));
        assertEquals(List.of("Ranger does not know how urgent or important \"craft\" is against their other work, so they have"
                + " done nothing about it."), told);
        assertEquals(List.of(), toTheAi);
    }

    /** The line names the companion by the name the route is given, whatever it is. */
    @Test
    void theOwnerHearsTheCannotWeighLineWithTheNameGiven() {
        EscalationRoute.carryOut("Wren", new Asked.TheOwner("craft"), told::add, toTheAi::add);
        assertEquals(List.of("Wren does not know how urgent or important \"craft\" is against their other work, so they have"
                + " done nothing about it."), told);
    }

    @Test
    void nobodyMeansNothingAtAll() {
        carryOut(new Asked.Nobody());
        assertEquals(List.of(), told);
        assertEquals(List.of(), toTheAi);
    }
}
