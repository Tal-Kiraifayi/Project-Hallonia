package dev.hallonia.spike.core;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.function.BiPredicate;

/**
 * How many of each piece there are, as those in no record the container may hold now (the stored-record page of bug
 * #434, section 3 and group 5 of section 10.5). Counted, because of two equal pieces one can be in no record and the
 * other still be in it. {@link RecordKeeper} has that count and is the only one to fill or cut it;
 * {@link LeftOutAtTheQuit} and {@link OmissionNotice} count with one of their own.
 *
 * @param <I> the platform's item
 */
final class OmissionCount<I> {
    private final BiPredicate<I, I> same;
    private List<I> pieces = List.of();

    /**
     * @param same whether two pieces are the same item, data and amount; where they lie does not count. Pure: it
     *     compares and does nothing else
     */
    OmissionCount(BiPredicate<I, I> same) {
        this.same = same;
    }

    /** What is counted now, equal pieces as often as they count. */
    List<I> pieces() {
        return pieces;
    }

    /** The container surely holds all but these: nothing from before stays in the count. */
    void replaceWith(Collection<I> leftOut) {
        pieces = List.copyOf(leftOut);
    }

    /** The container may soon hold a record that leaves out these: of each kind the smaller number stays. */
    void cutTo(Collection<I> leftOut) {
        List<I> unmatched = new ArrayList<>(leftOut);
        List<I> kept = new ArrayList<>(pieces);
        kept.removeIf(piece -> !removeOne(unmatched, piece));
        pieces = List.copyOf(kept);
    }

    /** Uses up one of this piece's kind; false if none is counted. */
    boolean useUp(I piece) {
        List<I> rest = new ArrayList<>(pieces);
        if (!removeOne(rest, piece)) {
            return false;
        }
        pieces = List.copyOf(rest);
        return true;
    }

    private boolean removeOne(List<I> from, I piece) {
        for (int index = 0; index < from.size(); index++) {
            if (same.test(from.get(index), piece)) {
                from.remove(index);
                return true;
            }
        }
        return false;
    }
}
