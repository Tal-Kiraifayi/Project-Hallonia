package dev.hallonia.spike.paper;

/**
 * Follows the age of a check's first body, looked at once a tick from the tick after it was made: a body that the
 * server ticks is 1 tick old at the first look. One that is still 0 is not ticked, while whatever steers it goes on
 * adding to its velocity (issue #411). No game type: unit-tested alone.
 */
final class FirstAge {
    private int looks;
    private int age;
    private boolean ageing;
    private int agedAtLook = -1;

    /** Looks at its age now; true once, at the first look, if the server has not ticked it. */
    boolean look(int ageNow) {
        looks++;
        ageing = ageNow > age;
        age = ageNow;
        if (agedAtLook < 0 && ageNow > 0) {
            agedAtLook = looks;
        }
        return looks == 1 && ageNow == 0;
    }

    /** True if its age went up between the last two looks. */
    boolean isAgeing() {
        return ageing;
    }

    /** For the check's line: the look at which it had been ticked, 1 as it should be; or what is known instead. */
    String line() {
        if (looks == 0) {
            return "none";
        }
        return agedAtLook < 0 ? "never,looks:" + looks : Integer.toString(agedAtLook);
    }
}
