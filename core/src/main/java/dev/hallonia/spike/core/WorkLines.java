package dev.hallonia.spike.core;

/**
 * The short line a companion answers with when it takes on a craft or a smelt, written once for both platforms. It is
 * the craft and smelt counterpart of the "will gather" line: said once, when the job's own first checks have passed, and
 * not when it is refused at the start (the owner, 2026-12-26, "Yes, like gather"). The item is in the line as an
 * {@link ItemLine} item, so the platform names it as the game does, as in the lines that end the job.
 */
public final class WorkLines {
    private WorkLines() {
    }

    /** "Ranger will craft 4 \u00d7 [Stick]." */
    public static ItemLine willCraft(String name, String item, int count) {
        return ItemLine.of(name + " will craft ").count(count, item).then(".");
    }

    /** "Ranger will smelt 2 \u00d7 [Charcoal]." */
    public static ItemLine willSmelt(String name, String item, int count) {
        return ItemLine.of(name + " will smelt ").count(count, item).then(".");
    }

    /** "Ranger will smelt all the [Charcoal] they can." For a smelt with no count. */
    public static ItemLine willSmeltAll(String name, String item) {
        return ItemLine.of(name + " will smelt all the ").item(item).then(" they can.");
    }
}
