package dev.hallonia.spike.core;

/** A noun with "a" or "an" in front, for chat lines: "an oak", "a torch". Goes by the first letter only. */
public final class Article {
    private static final String VOWELS = "aeiou";

    private Article() {
    }

    public static String of(String noun) {
        boolean vowel = !noun.isEmpty() && VOWELS.indexOf(Character.toLowerCase(noun.charAt(0))) >= 0;
        return (vowel ? "an " : "a ") + noun;
    }
}
