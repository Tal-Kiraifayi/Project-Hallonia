package dev.hallonia.spike.core;

import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;

/**
 * Which words typed after {@code /companion} are test commands: they stage a scene, or make something out of nothing,
 * for whoever tests. In a normal start they are for operators only ({@link StartMode#NORMAL}). Every word is one unless
 * it is on the list of the players' words, so a new word is an operator's until somebody puts it there.
 */
public final class TestWords {
    private static final String HUNGER = "hunger";
    /** Everyone's, in every start; {@code hunger} only with no word after it. */
    private static final Set<String> PLAYERS_WORDS = Set.of("follow", "hold", "come", "skin", "pack", "trade",
            "backlog", "resume", "drop", "ask", "book", "craft", "smelt", "gather", HUNGER);
    /** For operators in the demo too, each refused with a line of its own where it is carried out. */
    private static final Set<String> REFUSED_WHERE_CARRIED_OUT = Set.of("kit", "fresh", "mob");

    private TestWords() {
    }

    /**
     * {@code hunger} alone reads the hunger and is everyone's; with more words it sets it or gives food. Nothing typed
     * is no test command.
     */
    public static boolean isTest(List<String> typed) {
        return !typed.isEmpty() && (!PLAYERS_WORDS.contains(firstOf(typed)) || setsHunger(typed));
    }

    /**
     * What a player who is no operator is told in a normal start; empty for a player's word, and for a test word that
     * is refused where it is carried out.
     */
    public static Optional<String> refusal(List<String> typed) {
        if (setsHunger(typed)) {
            return Optional.of("Only an operator can set hunger or give food: it is a test command.");
        }
        return Optional.of(firstOf(typed))
                .filter(word -> isTest(typed) && !REFUSED_WHERE_CARRIED_OUT.contains(word))
                .map(word -> "Only an operator can use /companion " + word + ": it is a test command.");
    }

    private static boolean setsHunger(List<String> typed) {
        return typed.size() > 1 && firstOf(typed).equals(HUNGER);
    }

    private static String firstOf(List<String> typed) {
        return typed.isEmpty() ? "" : typed.getFirst().toLowerCase(Locale.ROOT);
    }
}
