package dev.hallonia.spike.core;

/**
 * A companion's hunger, healing and meals, as far as the companion itself runs them ({@link Nourishment}).
 *
 * @param <B> the companion's body
 */
interface Feeding<B> {
    /** False while it is too hungry to sprint. */
    boolean maySprint();

    /** A strike of its own hurt its target. */
    void struck();

    /** It is back after a death. */
    void isBackFed();

    /** It has this new body from now on. */
    void hasBody(B body);

    /** Its hunger's part of a tick, before its living body is moved in it. Starving can kill the body. */
    void tick(TickParts parts, Steering steering);

    boolean isEating();

    /** Goes on with its meal, or begins one if it is hungry or hurt enough for what its pack holds. */
    void eat();

    /** A meal under way is over: an uneaten piece goes back into the pack, or to its feet if it has no room there. */
    void stopEating();

    /** As {@link #stopEating}, but what has no room is kept beside the pack: its body goes, or stands still. */
    void stopEatingAndKeep();

    /** Of a companion that is never hungry and never eats. */
    static <B> Feeding<B> nothing() {
        return new Feeding<>() {
            @Override
            public boolean maySprint() {
                return true;
            }

            @Override
            public void struck() {
            }

            @Override
            public void isBackFed() {
            }

            @Override
            public void hasBody(B body) {
            }

            @Override
            public void tick(TickParts parts, Steering steering) {
            }

            @Override
            public boolean isEating() {
                return false;
            }

            @Override
            public void eat() {
            }

            @Override
            public void stopEating() {
            }

            @Override
            public void stopEatingAndKeep() {
            }
        };
    }
}
