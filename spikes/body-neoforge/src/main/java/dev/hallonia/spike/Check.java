package dev.hallonia.spike;

import net.minecraft.world.entity.Entity;

/** One claim about the companion body, proven or disproven inside its own arena. */
interface Check {
    String id();

    /** The claim in plain words, as it appears in the proposal. */
    String claim();

    int timeoutTicks();

    void start(Arena arena);

    /**
     * Called for every entity that joins the level from the first check tick on, while the check runs, in the middle of a
     * server tick and so before that tick's {@link #tick}: a check can see a projectile as it is launched. The entities
     * that join while the checks start, their own mannequins and mobs, are not passed on. Most checks ignore it.
     */
    default void entityJoined(Entity entity) {
    }

    /** Called once per server tick after {@link #start}. Returns an outcome to finish, or null to keep going. */
    Outcome tick(Arena arena, int tick);

    default Outcome onTimeout(Arena arena) {
        return Outcome.fail("timed out");
    }

    record Outcome(boolean pass, String detail) {
        static Outcome pass(String detail) {
            return new Outcome(true, detail);
        }

        static Outcome fail(String detail) {
            return new Outcome(false, detail);
        }
    }
}
