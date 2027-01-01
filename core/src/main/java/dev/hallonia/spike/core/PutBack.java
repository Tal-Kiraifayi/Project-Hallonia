package dev.hallonia.spike.core;

import java.util.ArrayList;
import java.util.List;
import java.util.function.BiPredicate;
import java.util.function.Consumer;
import java.util.function.Supplier;

/**
 * The undo of a move: every place the move writes to, as it was before the first write. Run, it puts each place back on
 * its own, and one that cannot be put back does not stop the next. A place that reads as it was is not written. What
 * counts is what a place reads as afterwards, not whether its write threw. If a place is not as it was at the end, the
 * first such place is thrown, with what it held and what it holds now, the others suppressed in it.
 */
public final class PutBack implements Runnable {
    /**
     * One place that a move writes to.
     *
     * @param name what a log calls it
     * @param before what it held before the move, a copy; null for nothing
     * @param read what it holds now
     * @param write puts something in it
     * @param same true if the first, what it held, and the second, what it holds, are the same
     */
    public record Place<T>(String name, T before, Supplier<T> read, Consumer<T> write, BiPredicate<T, T> same) {
        /** A place that cannot be read is not known to be as it was. */
        private boolean isAsBefore() {
            try {
                return same.test(before, read.get());
            } catch (RuntimeException unreadable) {
                return false;
            }
        }

        private void putBack() {
            if (isAsBefore()) {
                return;
            }
            RuntimeException refused = null;
            try {
                write.accept(before);
            } catch (RuntimeException threw) {
                refused = threw;
            }
            if (!isAsBefore()) {
                throw new IllegalStateException(name + " could not be put back: it held " + before + " and now holds "
                        + now(), refused);
            }
        }

        private String now() {
            try {
                return String.valueOf(read.get());
            } catch (RuntimeException unreadable) {
                return "what cannot be read";
            }
        }
    }

    private final List<Place<?>> places;

    public PutBack(List<? extends Place<?>> places) {
        this.places = List.copyOf(places);
    }

    /** The undo of a move that writes to these places and to those. */
    public PutBack and(PutBack those) {
        List<Place<?>> all = new ArrayList<>(places);
        all.addAll(those.places);
        return new PutBack(all);
    }

    @Override
    public void run() {
        TickParts each = new TickParts();
        places.forEach(place -> each.run(place::putBack));
        each.finish();
    }
}
