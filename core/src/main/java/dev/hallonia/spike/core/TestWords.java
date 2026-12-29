package dev.hallonia.spike.core;

import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;

/**
 * Which words typed after {@code /companion} are test commands: they stage a scene, or make something out of nothing,
 * for whoever tests. In a normal start they are for operators only ({@link StartMode#NORMAL}).
 */
public final class TestWords {
    private static final String HUNGER = "hunger";
    /** Refused with these lines, and open to everyone in the demo. */
    private static final Set<String> LOOKS = Set.of("swing", "pose");
    /** For operators in the demo too, each refused with a line of its own where it is carried out. */
    private static final Set<String> ALWAYS_OPERATORS_ONLY = Set.of("kit", "fresh", "mob");

    private TestWords() {
    }

    /** {@code hunger} alone reads the hunger and is everyone's; with more words it sets it or gives food. */
    public static boolean isTest(List<String> typed) {
        String word = firstOf(typed);
        return LOOKS.contains(word) || ALWAYS_OPERATORS_ONLY.contains(word) || setsHunger(typed);
    }

    /** What a player who is no operator is told in a normal start; empty for a word this does not refuse. */
    public static Optional<String> refusal(List<String> typed) {
        if (setsHunger(typed)) {
            return Optional.of("Only an operator can set hunger or give food: it is a test command.");
        }
        return Optional.of(firstOf(typed)).filter(LOOKS::contains)
                .map(word -> "Only an operator can use /companion " + word + ": it is a test command.");
    }

    private static boolean setsHunger(List<String> typed) {
        return typed.size() > 1 && firstOf(typed).equals(HUNGER);
    }

    private static String firstOf(List<String> typed) {
        return typed.isEmpty() ? "" : typed.getFirst().toLowerCase(Locale.ROOT);
    }
}
