package dev.hallonia.spike.core;

import java.util.Map;

/**
 * A food's game id in words that follow a count and "more": "golden apple" after "1 more", "golden apples" after
 * "2 more". The rule is the project's own: a food whose last word is one that is counted takes that word's plural ending,
 * and every other food stays as it is ("2 more bread", "3 more sweet berries"). So does a food not known here, which a
 * later version of the game may add.
 *
 * <p>{@link Plural} puts the count straight before its noun and adds an "s" to any noun; this line has a word between the
 * two, and foods that take no "s".
 */
public final class FoodWords {
    /** What each last word that is counted adds for any count but one. */
    private static final Map<String, String> PLURAL_ENDINGS = Map.ofEntries(
            Map.entry("apple", "s"),
            Map.entry("beetroot", "s"),
            Map.entry("bottle", "s"),
            Map.entry("bucket", "s"),
            Map.entry("carrot", "s"),
            Map.entry("cookie", "s"),
            Map.entry("eye", "s"),
            Map.entry("pie", "s"),
            Map.entry("porkchop", "s"),
            Map.entry("potato", "es"),
            Map.entry("slice", "s"),
            Map.entry("soup", "s"),
            Map.entry("stew", "s"));

    private FoodWords() {
    }

    /** The food with this id ("golden_apple") as it reads after this many more. The count itself is not in the answer. */
    public static String of(int count, String id) {
        String name = id.replace('_', ' ');
        if (count == 1) {
            return name;
        }
        String lastWord = name.substring(name.lastIndexOf(' ') + 1);
        return name + PLURAL_ENDINGS.getOrDefault(lastWord, "");
    }
}
