package dev.hallonia.spike.paper;

import dev.hallonia.spike.core.loop.Effect;
import dev.hallonia.spike.core.loop.Order;
import dev.hallonia.spike.core.loop.OrderResult;
import dev.hallonia.spike.core.loop.OrderWord;
import dev.hallonia.spike.core.loop.Outcome;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * The one entry point where a {@code follow}, {@code hold}, {@code gather} or {@code resume} is applied to a companion,
 * whoever gave it: the owner typing {@code /companion <word>}, or the AI's {@code give_order} (loop contract, section 3,
 * "The entry point"; the Epic 0 design's F0.2 limits: "an order reaches the companion only through the same entry point
 * as a typed command"). So every check a typed command meets, the AI's order meets, and both say the same lines.
 *
 * <p>The order of what happens here is the contract's last two checks, then the word: its arguments
 * ({@code refused_bad_argument}), then whether the companion has arrived ({@code refused_not_arrived}), then
 * {@link DemoCompanion#order}, {@link DemoCompanion#weigh} or {@link DemoCompanion#resume}, which weigh it against the
 * work in hand by the triage table. The typed command meets the arrival check earlier, as every typed word does, so a
 * typed order reaches this one only with a body; the AI's order meets it here. {@code NO_CHANGE} meets the same two
 * checks and applies nothing. Call only on the main server thread (G-08).
 */
final class CompanionOrders {
    /** The typed command's usage words for {@code gather}, which its help lists too. */
    static final String GATHER_USAGE = "gather <wood|crops> [count]";
    private static final String FOLLOW_SETS_ASIDE =
            " /companion follow brings it back to you and sets the job aside until /companion resume.";

    /**
     * Who is told what when an order is refused here: the owner who typed it hears the typed command's line, and for the
     * AI's order nobody is told (contract N8). The AI reads the refusal in its answer.
     */
    enum WhenRefused {
        TYPED {
            @Override
            void badArgument(DemoCompanion companion) {
                companion.tellOwner(gatherUsageLine());
            }

            @Override
            void notArrived(DemoCompanion companion) {
                companion.tellOwner(DemoCompanion.NAME + Arrival.WAITING);
            }
        },
        AI_ORDER {
            @Override
            void badArgument(DemoCompanion companion) {
            }

            @Override
            void notArrived(DemoCompanion companion) {
            }
        };

        /** Only {@code gather} takes arguments when typed, so the typed command's line is its usage line. */
        abstract void badArgument(DemoCompanion companion);

        abstract void notArrived(DemoCompanion companion);
    }

    private CompanionOrders() {
    }

    /**
     * Applies the order, and gives its outcome, its effects and the lines the owner was told while it was applied.
     *
     * @param arguments the word's own arguments: {@code kind} and {@code count} for {@code gather}, none for the others
     * @throws IllegalStateException if the triage table did not weigh a word it has a row for: the contract has no
     *     outcome for that, and the owner has been told so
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
            whenRefused.badArgument(companion);
            return outcomeOnly(Outcome.REFUSED_BAD_ARGUMENT);
        }
        if (!companion.hasArrived()) {
            whenRefused.notArrived(companion);
            return outcomeOnly(Outcome.REFUSED_NOT_ARRIVED);
        }
        WorkOutcome done = switch (word) {
            case FOLLOW -> obeyed(companion.order(DemoCompanion.Order.FOLLOW), word);
            case HOLD -> obeyed(companion.order(DemoCompanion.Order.HOLD), word);
            case GATHER -> gather(companion, order.get());
            case RESUME -> companion.resume();
            case NO_CHANGE -> WorkOutcome.of(Outcome.NO_CHANGE);
        };
        return new OrderResult(done.outcome(), done.effects(), List.of());
    }

    private static WorkOutcome obeyed(Optional<List<Effect>> effects, OrderWord word) {
        return new WorkOutcome(Outcome.DONE, effects.orElseThrow(() -> notWeighed(word)));
    }

    /** Started, or started after the unit in hand: the owner then hears what it will gather (contract, section 3). */
    private static WorkOutcome gather(DemoCompanion companion, Order order) {
        Errand errand = order.kind() == Order.Kind.WOOD ? new GatherWood(order.count()) : new HarvestCrops(order.count());
        WorkOutcome weighed = companion.weigh(errand).orElseThrow(() -> notWeighed(order.word()));
        if (weighed.carriedOut()) {
            companion.tellOwner(willGatherLine(order));
        }
        return weighed;
    }

    private static IllegalStateException notWeighed(OrderWord word) {
        return new IllegalStateException("the triage table did not weigh " + word.wire() + ", which it has a row for");
    }

    private static OrderResult outcomeOnly(Outcome outcome) {
        return new OrderResult(outcome, List.of(), List.of());
    }

    /** "/companion gather <wood|crops> [count]: a count from 1 to 256, 8 if you give none." */
    static String gatherUsageLine() {
        return "/companion " + GATHER_USAGE + ": a count from 1 to " + Order.MOST + ", " + Order.DEFAULT_COUNT
                + " if you give none.";
    }

    /** "Ranger will gather 8 logs from trees within 16 blocks of you. ..." or "Ranger will harvest 8 ripe plants ...". */
    static String willGatherLine(Order order) {
        String within = " within " + (int) WorkArea.SEARCH_RANGE + " blocks of you. ";
        String plan = order.kind() == Order.Kind.WOOD
                ? " will gather " + order.count() + " logs from trees" + within + "It takes only a tree it can take whole, and replants it."
                : " will harvest " + order.count() + " ripe plants" + within + "It plants each one again.";
        return DemoCompanion.NAME + plan + FOLLOW_SETS_ASIDE;
    }
}
