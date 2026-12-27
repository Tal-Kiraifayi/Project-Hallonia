package dev.hallonia.spike.core;

import java.util.Locale;

/** The lines of a join, and the lines a companion's owner is told of a trouble, each written once. */
public final class JoinLines {
    /** The log line of a join that finds the owner's companion still in the session, and keeps them. */
    static final String STILL_HERE = "joining: their companion is still here";

    /** The log line of a second login whose record has the word: what the companion had in memory since is dropped. */
    static final String PUT_BACK = "joining: their companion is put back to what the stored record holds";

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

    /**
     * What an owner is told when their companion's tick first throws: "Ranger has run into a problem and may not
     * respond."
     */
    public static String inTrouble(String name) {
        return name + " has run into a problem and may not respond.";
    }

    /**
     * What an owner is told when their companion's tick has kept failing and it was given a new body where it stood:
     * "Ranger kept running into a problem and was reset on the spot. They still have everything they carry." The
     * wording is Proposed.
     */
    public static String reset(String name) {
        return name + " kept running into a problem and was reset on the spot. They still have everything they carry.";
    }

    /**
     * What an owner is told when their companion kept failing even with a new body and a new companion has taken its
     * place: "Ranger could not recover, so a new Ranger has taken their place. They have everything the old one
     * carried." The wording is Proposed.
     */
    public static String replaced(String name) {
        return replaced(name, false, 0, 0);
    }

    /**
     * As {@link #replaced(String)}, and what was not handed over. If the old one had an errand or a backlog: " Their
     * work is forgotten, so ask them again." If something was dropped: " Some of it is on the ground beside you." If
     * something was lost, the second sentence does not say they have everything: "Not everything the old one carried
     * could be saved." The wording is Proposed.
     *
     * @param workForgotten the old one had an errand or a backlog
     * @param dropped how many stacks were dropped on the ground
     * @param lost how many stacks could not be saved at all
     */
    public static String replaced(String name, boolean workForgotten, int dropped, int lost) {
        StringBuilder line = new StringBuilder(name + " could not recover, so a new " + name + " has taken their place.");
        line.append(lost > 0 ? " Not everything the old one carried could be saved."
                : " They have everything the old one carried.");
        if (workForgotten) {
            line.append(" Their work is forgotten, so ask them again.");
        }
        if (dropped > 0) {
            line.append(" Some of it is on the ground beside you.");
        }
        return line.toString();
    }

    /**
     * What an owner whose join threw is told: "Ranger could not join you because of a problem on the server. Leave and
     * join again to try once more."
     */
    public static String couldNotJoin(String name) {
        return name + " could not join you because of a problem on the server. Leave and join again to try"
                + " once more.";
    }

    /**
     * What an owner is told whose companion's record cannot be read, so that nobody comes in this login: "I can't read
     * what Ranger carries, so they stay away. Nothing of it is lost." The wording is Proposed.
     */
    public static String cannotReadWhatTheyCarry(String name) {
        return "I can't read what " + name + " carries, so they stay away. Nothing of it is lost.";
    }

    /**
     * What an owner is told whose second login found another record than the one their first login left, as after a
     * save that failed: "Ranger's pack is as it was at your last save." The wording is Proposed.
     */
    public static String asAtTheLastSave(String name) {
        return name + "'s pack is as it was at your last save.";
    }

    /** The log line that names the join rule's answer in words: "joining: ", then the answer, lower case, '_' as ' '. */
    public static String joining(JoinRule.Aim aim) {
        return "joining: " + aim.name().toLowerCase(Locale.ROOT).replace('_', ' ');
    }
}
