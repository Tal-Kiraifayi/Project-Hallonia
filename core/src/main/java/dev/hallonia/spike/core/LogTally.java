package dev.hallonia.spike.core;

/**
 * What became of the logs a gathering job cut, each counted once. Another plugin may let a log be cut with its drops
 * switched off, and may then drop the log itself: that log is picked up or lies there like any other, and only one of
 * which nothing came "dropped nothing".
 *
 * <p>No log is followed by itself, so a stray log that is picked up stands for one that dropped nothing.
 *
 * @param cut all the job cut
 * @param cutWithoutDrops those of them whose drops another plugin switched off
 * @param pickedUp the logs it picked up
 * @param seenLying the logs that lay at the trees as it left them and that it did not pick up later; asked only of a
 *     job that cut some without drops
 */
public record LogTally(int cut, int cutWithoutDrops, int pickedUp, int seenLying) {
    /** The logs of which nothing came, neither into the pack nor onto the ground. */
    public int droppedNothing() {
        return Math.clamp(cut - pickedUp - seenLying, 0, cutWithoutDrops);
    }

    /** The logs that came of the cutting and are not in the pack. */
    public int leftLying() {
        return Math.max(0, cut - droppedNothing() - pickedUp);
    }

    /**
     * What counts toward the logs asked for: the ones brought, and the ones of which nothing came, as the job would
     * else fell the whole wood.
     */
    public int towardTheOrder() {
        return pickedUp + droppedNothing();
    }
}
