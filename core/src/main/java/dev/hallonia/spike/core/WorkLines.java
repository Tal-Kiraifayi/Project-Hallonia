package dev.hallonia.spike.core;

import java.time.Duration;

/**
 * The short line a companion answers with when it takes on a craft or a smelt, written once for both platforms. It is
 * the craft and smelt counterpart of the "will gather" line: said once, when the job's own first checks have passed, and
 * not when it is refused at the start (the owner, 2026-12-26, "Yes, like gather"). Items go by their game id, as in
 * the companion's other craft and smelt lines.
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

    /**
     * Told once when a move of the companion's items could be neither done nor undone ({@link ItemMoves}), and again
     * when the owner asks for something that moves items. It says nothing of where they are. The wording is Proposed.
     *
     * @param leaving true while they leave by themselves or are away: then nobody can reach their pack
     * @param secondLoginWait how long they wait for an owner put out by a second login; 0 if they do not
     */
    public static String itemsInDoubt(String name, boolean leaving, Duration secondLoginWait) {
        return "Something went wrong as " + name + " moved items, so some may be missing or doubled. " + name
                + (leaving ? " is leaving with what is in their pack, and moves no items when they are back either."
                : " has stopped work and moves no more items; they still follow and fight. Take what you need from"
                + " their pack.") + " This ends when an operator types /companion fresh, which keeps the pack, or when"
                + " you leave, which loses it" + (secondLoginWait.isZero() ? "." : "; if a second login puts you out,"
                + " only once you are away for " + Plural.of((int) secondLoginWait.toSeconds(), "second") + ".");
    }
}
