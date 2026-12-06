package dev.hallonia.spike.core;

/** A count with its noun, for log and chat lines: "1 log", "4 logs". */
public final class Plural {
    private Plural() {
    }

    public static String of(int count, String noun) {
        return count + " " + noun + (count == 1 ? "" : "s");
    }
}
