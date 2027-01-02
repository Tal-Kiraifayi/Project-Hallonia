package dev.hallonia.spike.paper;

import dev.hallonia.spike.core.CompanionEvents;
import dev.hallonia.spike.core.KnownError;
import dev.hallonia.spike.core.Presence;
import dev.hallonia.spike.core.Triage;
import dev.hallonia.spike.core.loop.AskRule;
import dev.hallonia.spike.core.loop.DecisionLines;
import dev.hallonia.spike.core.loop.Escalation;
import dev.hallonia.spike.core.loop.LifeBook;
import dev.hallonia.spike.core.loop.LifeEvent;
import dev.hallonia.spike.core.loop.TypedOrder;
import dev.hallonia.spike.core.loop.TypedWords;
import dev.hallonia.spike.paper.owner.Owner;
import dev.hallonia.spike.paper.workload.EscalationRoute;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.function.BiPredicate;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.function.Predicate;

/**
 * How the game side tells the AI loop about its companions: one made or ended (the demo on join, quit and
 * {@code /companion fresh}, and the check harness for its own companions), its owner's request
 * ({@code /companion ask}), an order their owner gave: typed, or chosen on the request screen, what their events table
 * escalated, and what their events table and triage table answered, for the decision log (S0.2.5). All on the main
 * server thread.
 */
interface LoopCompanions {
    /**
     * For a check's own demo that no loop is told of: nothing is told, no line of the decision log is made, and the
     * game behaves as with no AI attached (Epic 0 design, S0.2.1, criterion 10): a request gets the checks before it,
     * and then the line of open point a2. The plugin's own start always has a loop's core and its log
     * ({@link AiLoop.Started#companions}).
     */
    LoopCompanions NONE = new LoopCompanions() {
        @Override
        public void made(UUID ownerId, String ownerName, DemoCompanion companion, Owner owner, DecisionLines.Made why) {
        }

        @Override
        public void ended(UUID ownerId, DecisionLines.Ended why) {
        }

        @Override
        public AskRule.Answer ask(UUID ownerId, String typedWords, Presence presence) {
            return AskRule.answer(AskRule.words(typedWords), presence, true, false);
        }

        @Override
        public void typedOrderApplied(UUID ownerId, TypedOrder order) {
        }

        /** No AI drives the companion: open point f2's answer for each row. */
        @Override
        public void escalated(DemoCompanion companion, CompanionEvents.Decision decision, Escalation.Raised raised) {
            EscalationRoute.route(companion, decision, raised, false, event -> {
                throw new IllegalStateException("an event for the AI with no loop: " + event);
            }, asked -> EscalationRoute.askOwner(companion, asked));
        }

        @Override
        public void tableAnswered(DemoCompanion companion, CompanionEvents.Decision answer) {
        }

        @Override
        public void triaged(DemoCompanion companion, Triage.Decision answer) {
        }
    };

    void made(UUID ownerId, String ownerName, DemoCompanion companion, Owner owner, DecisionLines.Made why);

    /**
     * How a companion leaves by itself while its owner is still here: the demo's session puts it away, with all it
     * carries. The loop asks for it when an AI that drove a companion stays away (contract N15); it answers false if
     * there is nobody to put away. Nothing by default: the loop off, or a harness that makes its own companions, has no
     * way to give.
     */
    default void leavesBy(Predicate<UUID> putAway) {
    }

    /**
     * How a companion put away is brought back when its AI app talks again (slice 1b): by owner and the number of the
     * putting away, true if it was brought back. The same return as {@code /companion come}. Nothing by default.
     */
    default void returnsBy(BiPredicate<UUID, Long> bringBack) {
    }

    void ended(UUID ownerId, DecisionLines.Ended why);

    /**
     * {@code /companion ask <words>}: what came of it, by criterion 14's checks. Only {@link AskRule.Answer#RAISED} raises
     * an event; in every other case nothing is kept.
     */
    AskRule.Answer ask(UUID ownerId, String typedWords, Presence presence);

    /** An order the owner gave was taken on, with a word that raises the version (loop contract, section 6). */
    void typedOrderApplied(UUID ownerId, TypedOrder order);

    /**
     * The one route of what a companion's events table escalated (E-06 rows 6, 13 and 14), with the table's answer as
     * it gave it: the core says who is asked ({@link Escalation#whoIsAsked}), and this carries it out
     * ({@link EscalationRoute}). With no loop, or a companion the loop does not know or does not act on, as with no AI
     * attached (open point f2; decision 28, extended to rows 6, 13 and 14 by the Epic 0 design's S0.2.3 (Proposed)).
     */
    void escalated(DemoCompanion companion, CompanionEvents.Decision decision, Escalation.Raised raised);

    /** What the companion's events table answered, each time it is asked; the core says which answers write a line. */
    void tableAnswered(DemoCompanion companion, CompanionEvents.Decision answer);

    /**
     * Their owner left for a second login and they wait: the owner is not online, so they are not a companion a call
     * may act on (contract, "Which companion a call acts on"). Nothing else about them is forgotten. By default
     * nothing is done.
     */
    default void waits(UUID ownerId) {
    }

    /** Their owner's new login joined in time: they are a companion of an online player again. */
    default void isBack(UUID ownerId) {
    }

    /**
     * They left by themselves and are put away: known still, and not a companion a call may act on until
     * {@link #cameBack}. Not ended. By default nothing is done.
     */
    default void isPutAway(UUID ownerId, long number) {
    }

    /** Their owner brought them back after {@link #isPutAway}: a companion a call may act on again. */
    default void cameBack(UUID ownerId) {
    }

    /** This owner joined and no companion came, for this reason; the AI app is told it. By default nothing is done. */
    default void didNotCome(UUID ownerId, String ownerName, KnownError why) {
    }

    /** Something happened to the companion that the decision log keeps ({@link LifeEvent}). By default nothing is done. */
    default void happened(DemoCompanion companion, LifeEvent event) {
    }

    /**
     * The newest entries of this owner's companion's Book of Life, each told to {@code owner} on a tick to come,
     * if they are here still when its turn to be read comes. By default nothing is done: there is no log to read.
     */
    default void tellBook(UUID ownerId, String name, boolean placesAndWords, BooleanSupplier isHere,
                          Consumer<String> owner) {
    }

    /** What the log says for this owner's companion's Book of Life; empty until it was read. By default: nothing. */
    default Optional<LifeBook.FromLog> lifeBook(UUID ownerId, String name, boolean placesAndWords) {
        return Optional.of(LifeBook.FromLog.nothingBut(List.of()));
    }

    /** That owner left, and no companion had come. */
    default void leftWithNobody(UUID ownerId) {
    }

    /** What the triage table answered for a new order to the companion (E-06 row 1). */
    void triaged(DemoCompanion companion, Triage.Decision answer);

    /** As {@link #triaged}, of an order refused as the backlog has no room. By default nothing is done: no log. */
    default void triagedAndRefused(DemoCompanion companion, Triage.Decision answer) {
    }

    /**
     * The one rule for an order the owner gave in the game, typed after {@code /companion} or chosen on the request screen
     * as the typed word it stands for ({@code craft} or {@code smelt}): a word that changes what the companion does raises
     * its version when taken on, as {@link TypedWords} says for each, and so does to queued events what a typed order does
     * (contract, section 6; N11). Not when it comes to nothing.
     *
     * @param takenOn the order as taken on, or empty if it came to nothing
     */
    default void ownerOrdered(UUID ownerId, Optional<TypedOrder> takenOn) {
        takenOn.filter(order -> TypedWords.raiseTheVersion(order.word()))
                .ifPresent(order -> typedOrderApplied(ownerId, order));
    }

    /**
     * The typed {@code come} that brought back a companion who had left by itself, after {@link #cameBack}: written to
     * the decision log, and not told by {@link #ownerOrdered}, as the return has raised the version already (contract,
     * section 6: one order, one version). By default nothing is done.
     */
    default void broughtBackBy(UUID ownerId, TypedOrder come) {
    }
}
