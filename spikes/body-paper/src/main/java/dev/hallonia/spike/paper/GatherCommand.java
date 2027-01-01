package dev.hallonia.spike.paper;

import dev.hallonia.spike.core.loop.Order;
import dev.hallonia.spike.core.loop.OrderWord;
import dev.hallonia.spike.core.loop.Outcome;
import dev.hallonia.spike.core.loop.TypedOrder;
import dev.hallonia.spike.paper.workload.Workload;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.bukkit.entity.Player;

/**
 * {@code /companion gather <wood|crops> [count]}: sends the companion to fell trees or to harvest ripe crops
 * near its owner. The order is applied through the one entry point the AI's order reaches too
 * ({@link CompanionOrders}), which checks the words, weighs the order against the job in hand ({@link Workload}) and says
 * what it will do. {@code /companion follow} or {@code hold} brings it back and sets the job aside, to be taken up again
 * with {@code resume}.
 */
final class GatherCommand implements Subcommand {
    @Override
    public String usage() {
        return CompanionOrders.GATHER_USAGE;
    }

    @Override
    public List<String> options() {
        return List.of("wood", "crops");
    }

    @Override
    public Optional<TypedOrder> run(Player player, DemoCompanion companion, List<String> words) {
        Map<String, Object> arguments = arguments(words);
        Outcome outcome = CompanionOrders.apply(companion, OrderWord.GATHER, arguments,
                CompanionOrders.WhenRefused.TYPED).outcome();
        return outcome.raisesTheVersion()
                ? Order.checked(OrderWord.GATHER, arguments).map(taken -> new TypedOrder(OrderWord.GATHER.wire(),
                        CompanionOrders.gatherErrand(taken).arguments(), outcome))
                : Optional.empty();
    }

    /**
     * The typed words as the order's arguments: the first is the kind, the second the count, as typed. A count that is not
     * a whole number is passed on as typed, for the entry point to refuse. Further words are ignored, as a typed command
     * ignores them (loop contract, section 3).
     */
    private static Map<String, Object> arguments(List<String> words) {
        Map<String, Object> arguments = new HashMap<>();
        if (!words.isEmpty()) {
            arguments.put(Order.KIND, words.getFirst());
        }
        if (words.size() > 1) {
            arguments.put(Order.COUNT, countAsTyped(words.get(1)));
        }
        return arguments;
    }

    private static Object countAsTyped(String word) {
        try {
            return (long) Integer.parseInt(word);
        } catch (NumberFormatException notANumber) {
            return word;
        }
    }
}
