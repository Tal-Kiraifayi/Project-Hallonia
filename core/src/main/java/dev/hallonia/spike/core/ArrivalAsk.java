package dev.hallonia.spike.core;

import java.util.function.BooleanSupplier;

/**
 * A yes to "may the owner use this place" that lasts for one stay there and no longer. A no is never kept, so asking
 * again after a no asks again; a yes is kept only until the errand is set aside or walks away, because a neighbour may
 * claim the place meanwhile. The question is asked only when no yes is held, and the yes is held only after the answer.
 * Another plugin's listener runs inside the question and may set the errand aside: that cancels the question, and its
 * answer, whatever it is, is not kept.
 */
public final class ArrivalAsk {
    /** What came of asking. */
    public enum Answer {
        YES,
        NO,
        /** The stay ended while the question was out: neither a yes nor a no, and the tick that asked is over. */
        CANCELLED
    }

    private boolean granted;
    private int stays;

    /** Asks only when no yes is held, and holds a yes only once it has been given and the stay has not ended. */
    public Answer allows(BooleanSupplier ask) {
        if (granted) {
            return Answer.YES;
        }
        int staying = stays;
        boolean answer = ask.getAsBoolean();
        if (staying != stays) {
            return Answer.CANCELLED;
        }
        granted = answer;
        return answer ? Answer.YES : Answer.NO;
    }

    /** True while a yes is held, so that {@link #allows} would answer without asking. */
    public boolean holdsAYes() {
        return granted;
    }

    /** The stay is over (paused, set aside, walked away): the next arrival asks again, and a question out is cancelled. */
    public void forget() {
        granted = false;
        stays++;
    }
}
