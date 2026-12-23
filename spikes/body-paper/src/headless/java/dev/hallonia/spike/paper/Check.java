package dev.hallonia.spike.paper;

/** One claim about the companion body, proven or disproven inside its own arena. */
interface Check {
    String id();

    /** The claim in plain words, as it appears in the proposal. */
    String claim();

    int timeoutTicks();

    void start(Arena arena);

    /** Called once per server tick after {@link #start}. Returns an outcome to finish, or null to keep going. */
    Outcome tick(Arena arena, int tick);

    default Outcome onTimeout(Arena arena) {
        return Outcome.fail("timed out");
    }

    /**
     * Called by the harness when {@link #start}, {@link #tick} or {@link #onTimeout} threw, so that a check that holds a
     * floor can put it back; the throw is then the check's outcome. A check that returned an outcome has already ended
     * its scene. Nothing by default; what it puts back must be safe to put back again.
     */
    default void onThrow(Arena arena) {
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
