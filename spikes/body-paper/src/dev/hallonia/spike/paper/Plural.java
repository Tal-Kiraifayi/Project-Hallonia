package dev.hallonia.spike.paper;

/** A count with its noun, for log and chat lines: "1 log", "4 logs". */
final class Plural {
    private Plural() {
    }

    static String of(int count, String noun) {
        return count + " " + noun + (count == 1 ? "" : "s");
    }
}
