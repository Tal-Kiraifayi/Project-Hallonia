package dev.hallonia.spike.core;

/**
 * The short line a companion answers with when it takes on a craft or a smelt, written once for both platforms. It is
 * the craft and smelt counterpart of the "will gather" line: said once, when the job's own first checks have passed, and
 * not when it is refused at the start (the owner, 2026-12-26, "Yes, like gather"). Items go by their game id, as in
 * the companion's other craft and smelt lines. With them, what it says when its pack can't be saved, or a piece of it.
 */
public final class WorkLines {
    private WorkLines() {
    }

    /** "Ranger will craft 4 stick." */
    public static String willCraft(String name, String item, int count) {
        return name + " will craft " + count + " " + item + ".";
    }

    /** "Ranger will smelt 2 charcoal." */
    public static String willSmelt(String name, String item, int count) {
        return name + " will smelt " + count + " " + item + ".";
    }

    /** "Ranger will smelt all the charcoal they can." For a smelt with no count. */
    public static String willSmeltAll(String name, String item) {
        return name + " will smelt all the " + item + " they can.";
    }

    /** The companion stands still while its stored record is frozen. The wording is Proposed. */
    public static String packNotSaved() {
        return "I can't save my pack right now, so I'm standing still until I can.";
    }

    /** As {@link #packNotSaved}, on a server that saves no players: no wait ends that. The wording is Proposed. */
    public static String playersNotSaved() {
        return "This server doesn't save its players, so I can't save my pack. I'm standing still until you log out and"
                + " back in.";
    }

    /** A piece in the pack that no record can hold. The wording is Proposed. */
    public static String cannotSave(String item) {
        return "I can't save this: " + item + ". Please take it out before you log out.";
    }
}
