package dev.hallonia.spike.core;

/**
 * One shut door or gate that a companion is to open, as the game side sees it while its owner is asked for
 * ({@link #openAsItsOwner}): the same steps, in the same order, on both platforms. Other plugins and mods run inside
 * the question, so the door and the owner are looked at again after it.
 */
public interface AskedDoor {
    /** What stands where the door was. */
    enum Now { SHUT, OPEN, GONE }

    /** False while the owner is not there to be asked, only looks on, or holds what a click would use. Asks nobody. */
    boolean canBeAskedNow();

    /** Asks whether the owner may open it: the one question of the opening. */
    boolean mayUse();

    /** What stands there now, read anew. */
    Now look();

    /** Opens it, as a hand does. */
    void swingOpen();

    /** What stands there, as {@link Doors#dataAt} says it. */
    String data();

    /**
     * Opens the door if its owner may. One that stands open after the question is open, also after a no: a plugin may
     * refuse the click and open the door itself. One that is gone by then is looked at again on the next tick. An owner
     * who went while they were asked has refused nothing.
     */
    default Doors.Opening openAsItsOwner() {
        if (!canBeAskedNow()) {
            return Doors.Opening.NOT_NOW;
        }
        boolean allowed = mayUse();
        Now after = look();
        if (after == Now.GONE) {
            return Doors.Opening.NOT_NOW;
        }
        if (after == Now.SHUT) {
            if (!allowed) {
                return canBeAskedNow() ? Doors.Opening.FORBIDDEN : Doors.Opening.NOT_NOW;
            }
            swingOpen();
        }
        return Doors.Opening.opened(data());
    }
}
