package dev.hallonia.spike.core.loop;

import java.math.BigDecimal;
import java.math.BigInteger;
import java.util.Arrays;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/**
 * An order whose arguments have been checked (loop contract, section 3, "Arguments and letter case"): its word and, for
 * {@code gather}, what to gather and how many. The typed command and the AI's {@code give_order} both reach the game's
 * entry point with their arguments, and both are checked here, so every argument a typed command meets, the AI's order
 * meets.
 *
 * @param kind what a {@code gather} gathers; {@code null} for every other word
 * @param count how many a {@code gather} gathers; 0 for every other word
 */
public record Order(OrderWord word, Kind kind, int count) {
    /** What a {@code gather} takes: the typed command's {@code wood} or {@code crops}. */
    public enum Kind { WOOD, CROPS }

    /** {@code gather}'s count when none is given: the typed command's default. */
    public static final int DEFAULT_COUNT = 8;
    /** {@code gather}'s largest count: the typed command's. */
    public static final int MOST = 256;
    public static final String KIND = "kind";
    public static final String COUNT = "count";

    /**
     * The order, or empty if an argument is missing, unknown or out of range, or given to a word that takes none: the
     * outcome {@code refused_bad_argument}. {@code given} holds only the word's arguments, keyed {@code kind} and
     * {@code count}.
     */
    public static Optional<Order> checked(OrderWord word, Map<String, ?> given) {
        Map<String, ?> arguments = withoutNullsLeftOut(given);
        if (word != OrderWord.GATHER) {
            return arguments.isEmpty() ? Optional.of(new Order(word, null, 0)) : Optional.empty();
        }
        if (!Set.of(KIND, COUNT).containsAll(arguments.keySet())) {
            return Optional.empty();
        }
        Optional<Kind> kind = kindOf(arguments.get(KIND));
        Optional<Integer> count = arguments.containsKey(COUNT) ? countOf(arguments.get(COUNT)) : Optional.of(DEFAULT_COUNT);
        return kind.isPresent() && count.isPresent()
                ? Optional.of(new Order(word, kind.get(), count.get()))
                : Optional.empty();
    }

    /**
     * A {@code kind} or {@code count} given as null counts as left out (loop contract, section 3, "Arguments and letter case"; Proposed, 2026-12-07): with
     * {@code gather} a null count takes the default and a null kind is missing; with a word that takes none, neither is an
     * argument at all. A key no word takes is an argument whatever its value, null included.
     */
    private static Map<String, ?> withoutNullsLeftOut(Map<String, ?> given) {
        Map<String, Object> kept = new HashMap<>(given);
        kept.entrySet().removeIf(entry -> entry.getValue() == null && (KIND.equals(entry.getKey()) || COUNT.equals(entry.getKey())));
        return kept;
    }

    /** {@code wood} or {@code crops}, compared without regard to letter case, as the typed command's are. */
    private static Optional<Kind> kindOf(Object kind) {
        return kind instanceof String text
                ? Arrays.stream(Kind.values()).filter(known -> known.name().equalsIgnoreCase(text)).findFirst()
                : Optional.empty();
    }

    /**
     * A whole number from 1 to {@link #MOST}. JSON Schema's "integer", which the tool's input schema names, is any number
     * with no fraction, so 8.0 is 8.
     */
    private static Optional<Integer> countOf(Object count) {
        BigDecimal number;
        try {
            number = switch (count) {
                case Long whole -> BigDecimal.valueOf(whole);
                case Integer whole -> BigDecimal.valueOf(whole);
                case BigInteger whole -> new BigDecimal(whole);
                case Double decimal -> BigDecimal.valueOf(decimal);
                case null, default -> null;
            };
        } catch (NumberFormatException notFinite) {
            return Optional.empty();
        }
        if (number == null || number.stripTrailingZeros().scale() > 0
                || number.compareTo(BigDecimal.ONE) < 0 || number.compareTo(BigDecimal.valueOf(MOST)) > 0) {
            return Optional.empty();
        }
        return Optional.of(number.intValueExact());
    }
}
