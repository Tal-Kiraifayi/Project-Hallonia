package dev.hallonia.spike.core;

/**
 * What a companion's presence is. The game answers it in one place, and every reader takes that answer rather than
 * working it out from the body (the Epic 0 design, decision 37; the loop contract, section 3, the row
 * {@code refused_unloaded}). The ask rule reads it, and the snapshot gives each value a word of the loop contract's
 * section 2.
 */
public enum Presence {
    /**
     * No body yet: there has been no ground beside their owner to put one on, or the world has refused each one made
     * ({@link BodyPresence#refusedLine}). The snapshot's {@code arriving}.
     */
    NOT_ARRIVED,
    /** A live body in the world. The snapshot's {@code alive}. */
    HERE,
    /** Dead, in the return. The snapshot's {@code dead}. */
    DEAD,
    /**
     * The body gone with an unloaded area, the tick before the companion's own tick has seen it go included. The
     * snapshot's {@code unloaded}.
     */
    AWAY;

    /**
     * The one answer, from four facts about the companion's body, which their body's owner on the game side gives (the
     * Epic 0 design, decision 37; the loop contract, section 3, the row {@code refused_unloaded}). Away is asked first:
     * <table>
     *   <caption>The answer for each row; "any" is not asked</caption>
     *   <tr><th>There is a body</th><th>That body is gone with its area</th><th>That body is dead</th>
     *       <th>A place is kept from an unload</th><th>Answer</th></tr>
     *   <tr><td>no</td><td>any</td><td>any</td><td>yes</td><td>{@link #AWAY}</td></tr>
     *   <tr><td>no</td><td>any</td><td>any</td><td>no</td><td>{@link #NOT_ARRIVED}</td></tr>
     *   <tr><td>yes</td><td>yes</td><td>any</td><td>any</td><td>{@link #AWAY}</td></tr>
     *   <tr><td>yes</td><td>no</td><td>yes</td><td>any</td><td>{@link #DEAD}</td></tr>
     *   <tr><td>yes</td><td>no</td><td>no</td><td>any</td><td>{@link #HERE}</td></tr>
     * </table>
     * A body gone with its area is away even before the companion's own tick has seen it go, and even when it is dead
     * to the game: a body taken out with its area while its health is above 0 is not alive. Not arrived is then only
     * for a companion that has not yet had a body.
     *
     * <p>No caller makes the combinations the table does not ask: with no body, whether that body is gone or dead; with
     * a body, a place kept, which is met only inside the step that takes a body gone with its area out of the world, so
     * with gone.
     */
    public static Presence answer(boolean hasBody, boolean goneWithItsArea, boolean dead, boolean placeKept) {
        boolean away = hasBody ? goneWithItsArea : placeKept;
        if (away) {
            return AWAY;
        }
        if (!hasBody) {
            return NOT_ARRIVED;
        }
        return dead ? DEAD : HERE;
    }
}
