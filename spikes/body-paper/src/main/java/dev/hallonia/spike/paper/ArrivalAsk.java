package dev.hallonia.spike.paper;

import java.util.function.BooleanSupplier;

/**
 * A yes to "may the owner use this place" that lasts for one stay there and no longer. A no is never kept, so asking
 * again after a no asks again; a yes is kept only until the errand is set aside or walks away, because a neighbour may
 * claim the place meanwhile. The question is asked only when no yes is held, and the yes is held only after the answer.
 */
final class ArrivalAsk {
    private boolean granted;

    /** True if the owner may; asks only when no yes is held, and holds a yes only once it has been given. */
    boolean allows(BooleanSupplier ask) {
        if (!granted) {
            granted = ask.getAsBoolean();
        }
        return granted;
    }

    /** The stay is over (paused, set aside, walked away): the next arrival asks again. */
    void forget() {
        granted = false;
    }
}
