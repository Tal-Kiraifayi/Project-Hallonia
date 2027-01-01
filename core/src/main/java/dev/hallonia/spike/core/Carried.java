package dev.hallonia.spike.core;

/**
 * What a companion of the session carries, as the companion itself needs it: its body shows what is worn and held, and
 * its owner's screen of it ends with the companion. The items belong to the platform's own pack, which outlives the
 * companion: nothing here gives, takes or moves one.
 *
 * @param <B> the companion's body
 */
public interface Carried<B> {
    /**
     * The worn and held items on this body, as the pack has them now. Asked for each new body, and once a tick of a
     * living one: what is unchanged since is not put on again.
     */
    void dress(B body);

    /**
     * True if its owner clicked in the pack's screen, or closed it, since this was last asked. What is worn and held is
     * then put on anew, also in the middle of a meal, which ends ({@link Feeding#stopEating}), as on Paper.
     */
    boolean wasClicked();

    /** From now on its owner may open the pack and move items in it. */
    void opens();

    /** From now on no screen of this companion's moves an item, whether or not it has closed yet. */
    void shuts();

    /** A companion that carries nothing. */
    static <B> Carried<B> nothing() {
        return new Carried<>() {
            @Override
            public void dress(B body) {
            }

            @Override
            public boolean wasClicked() {
                return false;
            }

            @Override
            public void opens() {
            }

            @Override
            public void shuts() {
            }
        };
    }
}
