package dev.hallonia.spike.paper;

import dev.hallonia.spike.core.CompanionEvents;
import dev.hallonia.spike.core.loop.Escalation;
import dev.hallonia.spike.core.loop.Escalation.Asked;
import dev.hallonia.spike.core.loop.EventDetail;
import java.util.function.Consumer;

/**
 * Carries out who is asked about what the companion events table escalated (spike E-06, section 5, rows 6, 13 and 14).
 * Who is asked is the core's to say ({@link Escalation#whoIsAsked}), from the table's answer, the companion's presence
 * as {@link DemoCompanion#presence} answers it, never from the body, and whether an AI is attached; this only carries
 * the answer out. Both sides of {@link LoopCompanions} route through here, the loop's and the one with no loop.
 */
final class EscalationRoute {
    private EscalationRoute() {
    }

    /**
     * Asks the core who is asked, and carries the answer out.
     *
     * @param attached whether an AI is attached to drive this companion
     * @param toTheAi raises an event for the AI, through the loop
     */
    static void route(DemoCompanion companion, CompanionEvents.Decision decision, Escalation.Raised raised, boolean attached,
                      Consumer<EventDetail> toTheAi) {
        carryOut(Escalation.whoIsAsked(decision, raised, CompanionSnapshot.stateOf(companion), attached),
                companion::tellOwner, companion::note, toTheAi);
    }

    /**
     * The AI gets its event; the owner gets the line an order the triage table cannot weigh has always had
     * ({@link TriageLines#cannotWeigh}); the server's log gets one line naming the event, as it did before the table
     * escalated (for example "no row matches: owner far"); nobody, nothing.
     */
    static void carryOut(Asked asked, Consumer<String> owner, Consumer<String> log, Consumer<EventDetail> toTheAi) {
        switch (asked) {
            case Asked.TheAi theAi -> toTheAi.accept(theAi.event());
            case Asked.TheOwner theOwner -> owner.accept(TriageLines.cannotWeigh(theOwner.orderWord()));
            case Asked.TheServerLog theLog -> log.accept("no row matches: " + theLog.what().replace('_', ' '));
            case Asked.Nobody nobody -> {
            }
        }
    }
}
