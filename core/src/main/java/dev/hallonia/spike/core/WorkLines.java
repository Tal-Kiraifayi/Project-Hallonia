package dev.hallonia.spike.core;

/**
 * The short line a companion answers with when it takes on a craft or a smelt, written once for both platforms. It is
 * the craft and smelt counterpart of the "will gather" line: said once, when the job's own first checks have passed, and
 * not when it is refused at the start (the owner, 2026-12-26, "Yes, like gather"). Items go by their name as the game
 * shows it ({@link ItemNames}), as in
 * the companion's other craft and smelt lines.
 */
public final class WorkLines {
    private WorkLines() {
    }

    /** "Ranger will craft 4 \u00d7 Stick." */
    public static String willCraft(String name, String item, int count) {
        return name + " will craft " + ItemNames.count(count, item) + ".";
    }

    /** "Ranger will smelt 2 \u00d7 Charcoal." */
    public static String willSmelt(String name, String item, int count) {
        return name + " will smelt " + ItemNames.count(count, item) + ".";
    }

    /** "Ranger will smelt all the Charcoal they can." For a smelt with no count. */
    public static String willSmeltAll(String name, String item) {
        return name + " will smelt all the " + ItemNames.name(item) + " they can.";
    }
}
