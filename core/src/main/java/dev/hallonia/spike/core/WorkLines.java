package dev.hallonia.spike.core;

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
     */
    public static String itemsInDoubt(String name) {
        return "Something went wrong as " + name + " moved items, so some may be missing or doubled. " + name
                + " has stopped work and moves no more items until you join again or an operator types /companion"
                + " fresh; they still follow and fight. Take what you need from their pack before you leave: it is lost"
                + " then.";
    }
}
