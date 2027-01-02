package dev.hallonia.spike.core;

import java.util.List;
import java.util.OptionalDouble;
import java.util.function.Function;
import java.util.function.Supplier;

/**
 * Whether a look at an idle pack hands on the record made at the look before, or makes it anew (issue 478). The record
 * is made only when a sign differs from the one it was made at; a look that throws anywhere leaves nothing to hand on,
 * so the next look makes the record in full. A wrong record, handed on for ever, is the one thing it must never give.
 *
 * @param <R> the record
 */
public final class SameRecordAgain<R> {
    /**
     * What a look took in. Taking it in may itself change what the next look compares with ({@link ChangedSlots}), so
     * it is taken once for each look and by the look alone.
     *
     * @param slotsChanged a slot of the pack was added, removed or altered, in place included
     * @param besideChanged the same for the pieces beside the pack
     * @param failedSlots the slots whose piece could not be made into bytes
     * @param failedBeside the same beside the pack
     * @param ownerPages what the owner has written in the companion's book
     */
    public record Signs(boolean slotsChanged, boolean besideChanged, List<Integer> failedSlots,
                        List<Integer> failedBeside, int food, double saturation, OptionalDouble health,
                        OwnerPages ownerPages) {
        public Signs {
            failedSlots = List.copyOf(failedSlots);
            failedBeside = List.copyOf(failedBeside);
        }

        boolean sameAs(Signs before) {
            return !slotsChanged && !besideChanged && failedSlots.equals(before.failedSlots)
                    && failedBeside.equals(before.failedBeside) && food == before.food
                    && Double.compare(saturation, before.saturation) == 0 && health.equals(before.health)
                    && ownerPages.equals(before.ownerPages);
        }
    }

    private record Made<R>(Signs signs, R record) {
    }

    private Made<R> last;
    private int built;

    /**
     * @param takeIn takes in the pack's changes and answers the signs; may throw
     * @param build makes the record from the signs; may throw
     * @return the record of the look before if no sign differs, else a new one
     */
    public R look(Supplier<Signs> takeIn, Function<Signs, R> build) {
        Made<R> before = last;
        last = null; // on entry, before anything is taken in: a throw costs one full build, never a wrong record
        Signs signs = takeIn.get();
        R record;
        if (before != null && signs.sameAs(before.signs())) {
            record = before.record();
        } else {
            record = build.apply(signs);
            built++;
        }
        last = new Made<>(signs, record);
        return record;
    }

    /** Forgets the record: the next look makes it in full, as for a new login. */
    public void forget() {
        last = null;
    }

    /** How many records were made, as a count for tests. */
    public int built() {
        return built;
    }
}
