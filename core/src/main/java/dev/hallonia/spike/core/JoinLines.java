package dev.hallonia.spike.core;

import java.util.Locale;

/** The lines of a join, each written once. */
public final class JoinLines {
    private JoinLines() {
    }

    /** What a joining owner is told where the adapter has no help to add: "Ranger is your companion." */
    public static String welcome(String name) {
        return name + " is your companion.";
    }

    /** What a joining owner is told: the line above, then the adapter's help for its commands. */
    public static String welcome(String name, String help) {
        return welcome(name) + " " + help;
    }

    /** The log line that names the join rule's answer in words: "joining: ", then the answer, lower case, '_' as ' '. */
    public static String joining(JoinRule.Aim aim) {
        return "joining: " + aim.name().toLowerCase(Locale.ROOT).replace('_', ' ');
    }
}
