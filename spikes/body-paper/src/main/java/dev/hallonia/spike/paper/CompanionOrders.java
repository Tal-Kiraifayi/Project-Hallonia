package dev.hallonia.spike.paper;

import dev.hallonia.spike.core.Arrival;
import dev.hallonia.spike.core.DeathLines;
import dev.hallonia.spike.core.Plural;
import dev.hallonia.spike.core.Presence;
import dev.hallonia.spike.core.loop.Order;
import dev.hallonia.spike.core.loop.OrderResult;
import dev.hallonia.spike.core.loop.OrderWord;
import dev.hallonia.spike.core.loop.Outcome;
import dev.hallonia.spike.core.loop.Standstill;
import dev.hallonia.spike.paper.companion.Stance;
import dev.hallonia.spike.paper.errand.GatherWood;
import dev.hallonia.spike.paper.errand.HarvestCrops;
import dev.hallonia.spike.paper.owner.RecordingOwner;
import dev.hallonia.spike.paper.work.Errand;
import dev.hallonia.spike.paper.work.WorkArea;
import dev.hallonia.spike.paper.workload.CompanionVoice;
import dev.hallonia.spike.paper.workload.Escalate;
import dev.hallonia.spike.paper.workload.WorkOutcome;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Consumer;

/**
 * The one entry point where a {@code follow}, {@code hold}, {@code gather} or {@code resume} is applied to a companion,
 * whoever gave it: the owner typing {@code /companion <word>}, or the AI's {@code give_order} (loop contract, section 3,
 * "The entry point"; the Epic 0 design's F0.2 limits: "an order reaches the companion only through the same entry point
 * as a typed command"). So every check a typed command meets, the AI's order meets, and both say the same lines.
 *
 * <p>The order of what happens here is the contract's last four checks, then the word: its arguments
 * ({@code refused_bad_argument}), then whether the companion's body is away with an unloaded area
 * ({@code refused_unloaded}), then whether the companion has arrived ({@code refused_not_arrived}), then whether it
 * stands still ({@link Standstill}, whose reason has the outcome), then
 * {@link DemoCompanion#order}, {@link DemoCompanion#schedule} or {@link DemoCompanion#resume}, which weigh it against the
 * work in hand by the triage table. "Away" is asked before "not arrived", which is then only for a companion that has
 * not yet had a body, and the tick in which the body has gone but the companion's own tick has not yet seen it counts as
 * away (the Epic 0 design, decision 37; the loop contract, section 3, the row {@code refused_unloaded}; the owner,
 * 2026-12-08). The typed command meets the away and arrival checks earlier, as every typed word does, so a typed order
 * reaches these only with a body there; the AI's order meets them here. {@code NO_CHANGE} meets the same four checks
 * and applies nothing. Call only on the main server thread (G-08).
 */
final class CompanionOrders {
    /** The typed command's usage words for {@code gather}, which its help lists too. */
    static final String GATHER_USAGE = "gather <wood|crops> [count]";
    private static final String FOLLOW_SETS_ASIDE =
            " /companion follow brings them back to you and sets the job aside until /companion resume.";

    /**
     * Who is told what when an order is refused here: the owner who typed it hears the typed command's line, and for the
     * AI's order nobody is told (contract N8). The AI reads the refusal in its answer. An order the owner typed that the
     * triage table cannot weigh is escalated (E-06 row 14), and the route says who is asked.
     */
    enum WhenRefused {
        TYPED {
            @Override
            void badArgument(Consumer<String> owner) {
                owner.accept(gatherUsageLine());
            }

            @Override
            void unloaded(CompanionVoice voice) {
                voice.tellOwner(voice.unlessRefused(DeathLines.tooFarAwayLine(voice.name())));
            }

            @Override
            void notArrived(CompanionVoice voice) {
                voice.tellOwner(voice.unlessRefused(Arrival.waitingLine(voice.name())));
            }

            @Override
            void standsStill(CompanionVoice voice, Standstill why) {
                voice.tellOwner(why.line());
            }

            /**
             * The fallback for an order the tables cannot weigh: this entry point hands it on as E-06 row 14, since the
             * triage table's answer is not an events-table decision. The owner with no AI driving the companion, as
             * before; the AI otherwise (the Epic 0 design, S0.2.3).
             */
            @Override
            void cannotWeigh(OrderWord word, Escalate escalate) {
                DemoCompanion.escalateUnweighed(word.wire(), escalate);
            }
        },
        AI_ORDER {
            @Override
            void badArgument(Consumer<String> owner) {
            }

            @Override
            void unloaded(CompanionVoice voice) {
            }

            @Override
            void notArrived(CompanionVoice voice) {
            }

            @Override
            void standsStill(CompanionVoice voice, Standstill why) {
            }

            /** The AI's own word stays {@code refused_unknown_word} and raises nothing. */
            @Override
            void cannotWeigh(OrderWord word, Escalate escalate) {
            }
        };

        /** Only {@code gather} takes arguments when typed, so the typed command's line is its usage line. */
        abstract void badArgument(Consumer<String> owner);

        /**
         * Typed, the owner hears the typed command's line for a companion who is away: {@code tooFarAway}, with the name
         * of the companion in hand.
         */
        abstract void unloaded(CompanionVoice voice);

        /** Typed, the owner hears the waiting line, with the name of the companion in hand. */
        abstract void notArrived(CompanionVoice voice);

        /** Typed, the owner hears each time why the companion stands still. */
        abstract void standsStill(CompanionVoice voice, Standstill why);

        /** The triage table did not weigh the word. */
        abstract void cannotWeigh(OrderWord word, Escalate escalate);
    }

    private CompanionOrders() {
    }

    /**
     * Applies the order, and gives its outcome, its effects and the lines the owner was told while it was applied.
     *
     * @param arguments the word's own arguments: {@code kind} and {@code count} for {@code gather}, none for the others
     */
    static OrderResult apply(DemoCompanion companion, OrderWord word, Map<String, ?> arguments, WhenRefused whenRefused) {
        RecordingOwner.Recorded<OrderResult> applied = companion.recordingWhatTheOwnerIsTold(
                () -> applyRecorded(companion, word, arguments, whenRefused));
        OrderResult result = applied.result();
        return new OrderResult(result.outcome(), result.effects(), applied.told());
    }

    private static OrderResult applyRecorded(DemoCompanion companion, OrderWord word, Map<String, ?> arguments,
                                             WhenRefused whenRefused) {
        Optional<Order> order = Order.checked(word, arguments);
        if (order.isEmpty()) {
            whenRefused.badArgument(companion::tellOwner);
            return outcomeOnly(Outcome.REFUSED_BAD_ARGUMENT);
        }
        Presence presence = companion.presence();
        if (presence == Presence.AWAY) {
            whenRefused.unloaded(companion);
            return outcomeOnly(Outcome.REFUSED_UNLOADED);
        }
        if (presence == Presence.NOT_ARRIVED) {
            whenRefused.notArrived(companion);
            return outcomeOnly(Outcome.REFUSED_NOT_ARRIVED);
        }
        Optional<Standstill> still = companion.standstill();
        if (still.isPresent()) {
            whenRefused.standsStill(companion, still.get());
            return outcomeOnly(still.get().refusal());
        }
        Optional<WorkOutcome> done = switch (word) {
            case FOLLOW -> companion.order(Stance.Order.FOLLOW);
            case HOLD -> companion.order(Stance.Order.HOLD);
            case GATHER -> gather(companion, order.get());
            case RESUME -> Optional.of(companion.resume());
            case NO_CHANGE -> Optional.of(WorkOutcome.of(Outcome.NO_CHANGE));
        };
        return done.map(weighed -> new OrderResult(weighed.outcome(), weighed.effects(), List.of()))
                .orElseGet(() -> notWeighed(word, whenRefused, companion::escalated));
    }

    /**
     * Started, or started after the unit in hand: the owner then hears what it will gather (contract, section 3). Empty if
     * the triage table did not weigh it.
     */
    private static Optional<WorkOutcome> gather(DemoCompanion companion, Order order) {
        Optional<WorkOutcome> weighed = companion.schedule(gatherErrand(order));
        if (weighed.isPresent() && weighed.get().carriedOut()) {
            companion.tellOwner(willGatherLine(companion.name(), order));
        }
        return weighed;
    }

    /** The errand a checked {@code gather} order stands for. */
    static Errand gatherErrand(Order order) {
        return order.kind() == Order.Kind.WOOD ? new GatherWood(order.count()) : new HarvestCrops(order.count());
    }

    /**
     * The triage table did not weigh a word it has a row for: E-06 row 1 answered other than "use the triage table" (on a
     * no-row answer the workload has written its no-row line to the log), or the triage table answered "ask the owner".
     * Neither happens in play today. The contract has no outcome of its own for this, so the order is
     * refused as a word the companion cannot take, {@code refused_unknown_word}, and nothing is applied. Typed, it is
     * escalated as E-06 row 14: with no AI attached the owner hears the line the typed command gave before S0.2.2, with an
     * AI attached the AI is asked and the owner is told nothing; for the AI's order nobody is told (contract N8).
     */
    static OrderResult notWeighed(OrderWord word, WhenRefused whenRefused, Escalate escalate) {
        whenRefused.cannotWeigh(word, escalate);
        return outcomeOnly(Outcome.REFUSED_UNKNOWN_WORD);
    }

    private static OrderResult outcomeOnly(Outcome outcome) {
        return new OrderResult(outcome, List.of(), List.of());
    }

    /** "/companion gather <wood|crops> [count]: a count from 1 to 256, 8 if you give none." */
    static String gatherUsageLine() {
        return "/companion " + GATHER_USAGE + ": a count from 1 to " + Order.MOST + ", " + Order.DEFAULT_COUNT
                + " if you give none.";
    }

    /**
     * "Ranger will gather 8 logs from trees within 16 blocks of you. ..." or "Ranger will harvest 8 ripe plants ...";
     * "1 log" and "1 ripe plant" for a count of one.
     */
    static String willGatherLine(String name, Order order) {
        String within = " within " + (int) WorkArea.SEARCH_RANGE + " blocks of you. ";
        String plan = order.kind() == Order.Kind.WOOD
                ? " will gather " + Plural.of(order.count(), "log") + " from trees" + within
                        + "They take only a tree they can take whole, and replant it."
                : " will harvest " + Plural.of(order.count(), "ripe plant") + within + "They plant each one again.";
        return name + plan + FOLLOW_SETS_ASIDE;
    }
}
