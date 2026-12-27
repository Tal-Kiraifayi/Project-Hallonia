package dev.hallonia.spike.core;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.function.BiPredicate;

/**
 * How many of each piece without bytes the last good write left out of the record (the stored-record page of bug
 * #434, section 3 and group 5 of section 10.5). Only such a piece is in no record, so only it may leave the pack with
 * nothing written first; any other counts as held. Counted, because of two equal pieces one can be left out and the
 * other still be in the record. Hypothesis: nobody calls it yet.
 *
 * @param <I> the platform's item
 */
public final class OmissionCount<I> {
    private final BiPredicate<I, I> same;
    private final List<I> leftOut = new ArrayList<>();

    /** @param same whether two pieces are the same item and amount; the slot does not count */
    public OmissionCount(BiPredicate<I, I> same) {
        this.same = same;
    }

    /**
     * A good write left out exactly these pieces: the only thing that fills the count, and nothing of the write before
     * stays in it. Not for a write that threw.
     *
     * @param pieces copies, so that a later change of a piece in the pack changes nothing here
     */
    public void goodWriteLeftOut(Collection<I> pieces) {
        leftOut.clear();
        leftOut.addAll(pieces);
    }

    /** Whether a piece like this one is in no record. */
    public boolean isLeftOut(I piece) {
        return leftOut.stream().anyMatch(each -> same.test(each, piece));
    }

    /**
     * A piece goes out of the pack: uses up one of its kind.
     *
     * @return false if none like it is counted: it counts as held by the record
     */
    public boolean goesOut(I piece) {
        for (int index = 0; index < leftOut.size(); index++) {
            if (same.test(leftOut.get(index), piece)) {
                leftOut.remove(index);
                return true;
            }
        }
        return false;
    }
}
