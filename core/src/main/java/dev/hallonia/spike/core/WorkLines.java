package dev.hallonia.spike.core;

import java.time.Duration;

/**
 * The short line a companion answers with when it takes on a craft or a smelt, written once for both platforms. It is
 * the craft and smelt counterpart of the "will gather" line: said once, when the job's own first checks have passed, and
 * not when it is refused at the start (the owner, 2026-12-26, "Yes, like gather"). The item is in the line as an
 * {@link ItemLine} item, so the platform names it as the game does, as in the lines that end the job. With them, what
 * it says when its pack can't be saved, or a piece of it.
 */
public final class WorkLines {
    private static final String TAKE = " Take what you need from their pack.";

    /** How a companion with items in doubt is as its owner is told. */
    public enum InDoubt { HERE, DEAD, LEAVING }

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

    /**
     * Told once when a move of the companion's items could be neither done nor undone ({@link ItemMoves}), and again
     * when the owner asks for something that moves items. It says nothing of where they are. Confirmed
     * by the owner: what it says with {@code HERE} (2026-12-27), and for each the ending on logging out (2026-12-28,
     * "Yes, both (Recommended)"), true since the plugin's own record is live. The rest of {@code DEAD} and
     * {@code LEAVING} is Proposed.
     *
     * @param who whether they can follow, and whether their pack can be reached
     * @param secondLoginWait how long they wait for an owner put out by a second login; 0 if they do not
     */
    public static String itemsInDoubt(String name, InDoubt who, Duration secondLoginWait) {
        return "Something went wrong as " + name + " moved items, so some may be missing or doubled. " + name
                + switch (who) {
                    case HERE -> " has stopped work and moves no more items; they still follow and fight." + TAKE;
                    case DEAD -> " is dead, and moves no more items when they are back." + TAKE;
                    case LEAVING -> " is leaving with what is in their pack, and moves no items when they are back"
                            + " either.";
                } + " If you are an operator, /companion fresh ends this and keeps the pack, once it says \"" + name
                + " is as new\". Logging out and back in ends it too, and keeps the pack as it was last saved"
                + (secondLoginWait.isZero() ? "."
                : "; after a second login, once the server stops waiting for you ("
                + Plural.of((int) secondLoginWait.toSeconds(), "second") + ").");
    }

    /** The companion stands still while its stored record is frozen. Confirmed: the owner, 2026-12-28. */
    public static String packNotSaved() {
        return "I can't save my pack right now, so I'm standing still until I can.";
    }

    /** As {@link #packNotSaved}, on a server that saves no players: no wait ends that. The wording is Proposed. */
    public static String playersNotSaved() {
        return "This server doesn't save its players, so I can't save my pack. I'm standing still until you log out and"
                + " back in.";
    }

    /** A piece in the pack that no record can hold. Confirmed: the owner, 2026-12-28. */
    public static String cannotSave(String item) {
        return "I can't save this: " + item + ". Please take it out before you log out.";
    }

    /** As {@link #cannotSave}, with items in doubt: nothing is moved then, not at a log-out. The words are Proposed. */
    public static String cannotSaveOrHandBack(String item) {
        return "I can't save this: " + item + ". Something went wrong as I moved items, so I can't hand it back when"
                + " you log out, and you can lose it if it is still in my pack then. Please take it out now.";
    }
}
