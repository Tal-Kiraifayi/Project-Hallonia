package dev.hallonia.spike.paper;

import dev.hallonia.spike.core.CompanionEvents;
import dev.hallonia.spike.core.Presence;
import dev.hallonia.spike.core.loop.AskRule;
import dev.hallonia.spike.core.loop.Escalation;
import dev.hallonia.spike.core.loop.TypedWords;
import java.util.UUID;

/**
 * How the game side tells the AI loop about its companions: one made or ended (the demo on join, quit and
 * {@code /companion fresh}, and the check harness for its own companions), its owner's request
 * ({@code /companion ask}), an order their owner gave: typed, or chosen on the request screen, and what their events table
 * escalated. All on the main server thread.
 */
interface LoopCompanions {
    /**
     * With the loop off, nothing is told, and the game behaves as with no AI attached (Epic 0 design, S0.2.1,
     * criterion 10): a request gets the checks before it, and then the line of open point a2.
     */
    LoopCompanions NONE = new LoopCompanions() {
        @Override
        public void made(UUID ownerId, String ownerName, DemoCompanion companion, Owner owner) {
        }

        @Override
        public void ended(UUID ownerId) {
        }

        @Override
        public AskRule.Answer ask(UUID ownerId, String typedWords, Presence presence) {
            return AskRule.answer(AskRule.words(typedWords), presence, true, false);
        }

        @Override
        public void typedOrderApplied(UUID ownerId) {
        }

        /** No AI drives the companion: open point f2's answer for each row. */
        @Override
        public void escalated(DemoCompanion companion, CompanionEvents.Decision decision, Escalation.Raised raised) {
            EscalationRoute.route(companion, decision, raised, false, event -> {
                throw new IllegalStateException("an event for the AI with no loop: " + event);
            });
        }
    };

    void made(UUID ownerId, String ownerName, DemoCompanion companion, Owner owner);

    void ended(UUID ownerId);

    /**
     * {@code /companion ask <words>}: what came of it, by criterion 14's checks. Only {@link AskRule.Answer#RAISED} raises
     * an event; in every other case nothing is kept.
     */
    AskRule.Answer ask(UUID ownerId, String typedWords, Presence presence);

    /** An order the owner typed was carried out, with a word that raises the version (loop contract, section 6). */
    void typedOrderApplied(UUID ownerId);

    /**
     * The one route of what a companion's events table escalated (E-06 rows 6, 13 and 14), with the table's answer as
     * it gave it: the core says who is asked ({@link Escalation#whoIsAsked}), and this carries it out
     * ({@link EscalationRoute}). With no loop, or a companion the loop does not know or does not act on, as with no AI
     * attached (open point f2; decision 28, extended to rows 6, 13 and 14 by the Epic 0 design's S0.2.3 (Proposed)).
     */
    void escalated(DemoCompanion companion, CompanionEvents.Decision decision, Escalation.Raised raised);

    /**
     * The one rule for an order the owner gave in the game, typed after {@code /companion} or chosen on the request screen
     * as the typed word it stands for ({@code craft} or {@code smelt}): a word that changes what the companion does raises
     * its version when taken on, as {@link TypedWords} says for each, and so does to queued events what a typed order does
     * (contract, section 6; N11). Not when it comes to nothing.
     */
    default void ownerOrdered(UUID ownerId, String typedWord, boolean takenOn) {
        if (takenOn && TypedWords.raiseTheVersion(typedWord)) {
            typedOrderApplied(ownerId);
        }
    }
}
