package dev.hallonia.spike.core;

/** The line of a summon refused before it runs, written once for both platforms. */
public final class SummonLines {
    private SummonLines() {
    }

    /**
     * What the sender of a summon of a mannequin carrying the companion's tag is told, as a failure. The words are the
     * owner's; the tag is given, so each platform names its own.
     */
    public static String refused(String tag) {
        return "No companion was summoned: the tag " + tag + " is kept for companions Hallonia makes.";
    }
}
