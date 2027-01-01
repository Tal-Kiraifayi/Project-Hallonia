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
     * What an owner is told while something on the server refuses their companion's body: that they can't appear, the
     * likely cause, and that it is tried again. The owner's words (2026-12-30), written here only.
     */
    public static String bodyRefused(String name) {
        return name + " can't appear here: something on this server, probably a plugin or a mod, doesn't allow it."
                + " They'll keep trying.";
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
     * What an owner is told whose companion's saved pack cannot be read; the companion came all the same, with an empty
     * pack. One text for each known cause: "Ranger's saved pack can't be read: it was saved by a newer version of the
     * server. That isn't supported, so they came with an empty pack." Confirmed with that cause: the owner, 2026-12-28,
     * "Yes, keep them (Recommended)". The words of the cause NOT_OUR_SHAPE were not shown and are Proposed.
     */
    public static String cannotReadWhatTheyCarry(String name, Reading.Cause cause) {
        String why = switch (cause) {
            case NEWER_FORMAT -> "it was saved by a newer version of the server";
            case NOT_OUR_SHAPE -> "it is not in a form this version of the server knows";
        };
        return name + "'s saved pack can't be read: " + why
                + ". That isn't supported, so they came with an empty pack.";
    }

    /**
     * The one log line of a saved pack that cannot be read, once for each login: the reason code, the format found and
     * the format known, the owner, and where the old bytes are.
     *
     * @param owner the owner as other lines of the log name them
     * @param oldBytes where the old bytes are now, in words
     */
    public static String unreadablePackForTheLog(Reading reading, String owner, String oldBytes) {
        return "the saved pack of " + owner + " cannot be read, and the companion came with an empty pack and no kit:"
                + " reason " + reading.cause().code() + ", format found "
                + (reading.formatFound() == null ? "none" : reading.formatFound()) + ", format known "
                + CompanionRecord.FORMAT + "; the old bytes are " + oldBytes;
    }

    /**
     * What an owner is told when some items of their companion's saved pack cannot be read now, in the companion's own
     * voice; the companion came with the others, and the bytes of these are kept: "I can't read 1 of the things in my
     * pack, so I'm keeping it safe but can't show it. It may come back when the server has what it was made with."
     * Confirmed: the owner, 2026-12-28, "Yes, keep them (Recommended)".
     *
     * @param count how many items, at least one
     */
    public static String cannotReadSomeOfWhatTheyCarry(int count) {
        return count == 1
                ? "I can't read 1 of the things in my pack, so I'm keeping it safe but can't show it. It may come back"
                        + " when the server has what it was made with."
                : "I can't read " + count + " of the things in my pack, so I'm keeping them safe but can't show them."
                        + " They may come back when the server has what they were made with.";
    }

    /**
     * The one log line of items of a saved pack that cannot be read, once for each login: how many, that their bytes
     * are kept and written back, and what usually causes it. No bytes, nothing of the player but the owner.
     *
     * @param owner the owner as other lines of the log name them
     */
    public static String unreadItemsForTheLog(int count, String owner) {
        return "the stored record of " + owner + " has " + (count == 1 ? "1 item that could not be read; its bytes are"
                : count + " items that could not be read; their bytes are")
                + " kept in the record and written back as they were; usual causes are an item of a data pack, a"
                + " plugin or a newer version that is not on the server now";
    }

    /**
     * What an owner is told whose second login found another record than the one their first login left, as after a
     * save that failed: "Ranger's pack is as it was at your last save." Confirmed: the owner,
     * 2026-12-28, "Yes, keep them (Recommended)".
     */
    public static String asAtTheLastSave(String name) {
        return name + "'s pack is as it was at your last save.";
    }

    /** Told once to an owner who logs in while the body their last companion left is still being taken out. */
    public static String onItsWay(String name) {
        return name + " will join you as soon as the server has cleared away their old body.";
    }

    /** The log line that names the join rule's answer in words: "joining: ", then the answer, lower case, '_' as ' '. */
    public static String joining(JoinRule.Aim aim) {
        return "joining: " + aim.name().toLowerCase(Locale.ROOT).replace('_', ' ');
    }
}
