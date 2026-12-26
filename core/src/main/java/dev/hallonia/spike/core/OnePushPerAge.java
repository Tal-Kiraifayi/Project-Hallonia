package dev.hallonia.spike.core;

/**
 * The rule that a body is walked once per tick it has lived: steering adds a push to a body's velocity, and a body
 * the server does not tick never spends it, so a push added again on every call piles up and the body jumps when it
 * is ticked again. A push is due only if the body's age (ticks lived) differs from the age at the last push; the
 * first ask is always due. A body replaced by a new one starts again at age 0, which differs from any age it had
 * before it, so the new body's first push is due too. The rule knows no game class.
 */
public final class OnePushPerAge {
    private boolean pushed;
    private int ageAtLastPush;

    /** True, and remembered, if the body has been ticked since the last push (or none was made); else false. */
    public boolean due(int ageInTicks) {
        if (pushed && ageInTicks == ageAtLastPush) {
            return false;
        }
        pushed = true;
        ageAtLastPush = ageInTicks;
        return true;
    }
}
