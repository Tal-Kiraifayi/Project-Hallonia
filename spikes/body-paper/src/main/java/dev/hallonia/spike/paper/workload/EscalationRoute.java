package dev.hallonia.spike.paper.workload;

import dev.hallonia.spike.core.CompanionEvents;
import dev.hallonia.spike.core.loop.Escalation;
import dev.hallonia.spike.core.loop.Escalation.Asked;
import java.util.function.Consumer;

/**
 * Carries out who is asked about what the companion events table escalated (spike E-06, section 5, rows 6, 13 and 14).
 * Who is asked is the core's to say ({@link Escalation#whoIsAsked}), from the table's answer and whether an AI drives the
 * companion; this only carries the answer out. Both sides of
 * {@link dev.hallonia.spike.paper.LoopCompanions} route through here, the loop's and the one with no loop. Nothing here
 * asks where the companion is.
 */
public final class EscalationRoute {
    private EscalationRoute() {
    }

    /**
     * Asks the core who is asked, and carries the answer out.
     *
     * @param driven whether an AI drives this companion
     * @param toTheAi raises an event for the AI, through the loop
     * @param toTheOwner asks the owner in chat: through the loop where there is one, which writes the decision log's
     *     line for it (S0.2.5, criterion 9), and then {@link #askOwner}
     */
    public static void route(CompanionVoice companion, CompanionEvents.Decision decision, Escalation.Raised raised,
                             boolean driven, Consumer<Asked.TheAi> toTheAi, Consumer<Asked.TheOwner> toTheOwner) {
        carryOut(Escalation.whoIsAsked(decision, raised, driven), toTheAi, toTheOwner);
    }

    /** As {@link #carryOut(Asked, Consumer, Consumer)}, the owner asked here directly. */
    public static void carryOut(CompanionVoice companion, Asked asked, Consumer<Asked.TheAi> toTheAi) {
        carryOut(asked, toTheAi, theOwner -> askOwner(companion, theOwner));
    }

    /**
     * The AI gets its event; the owner gets the line an order the triage table cannot weigh has always had
     * ({@link TriageLines#cannotWeigh}); nobody, nothing. The server's log line for an answer of no row is written where
     * the table is asked ({@link Workload}), whoever is asked.
     */
    static void carryOut(Asked asked, Consumer<Asked.TheAi> toTheAi, Consumer<Asked.TheOwner> toTheOwner) {
        switch (asked) {
            case Asked.TheAi theAi -> toTheAi.accept(theAi);
            case Asked.TheOwner theOwner -> toTheOwner.accept(theOwner);
            case Asked.Nobody nobody -> {
            }
        }
    }

    /**
     * The one place row 14 asks the owner: the line an order the triage table cannot weigh has always had, from the
     * companion's name and the order word. The route above, and the loop for a {@code no_row_matches} that found no AI
     * after all (loop contract, N7 and section 6), both come here.
     */
    public static void askOwner(CompanionVoice companion, Asked.TheOwner asked) {
        companion.tellOwner(new TriageLines(companion.name()).cannotWeigh(asked.orderWord()));
    }
}
