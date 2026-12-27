package dev.hallonia.spike.core;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * Expectations: the stored-record page, section 3 (a piece whose bytes can't be made) and group 5 of section 10.5: the
 * pieces are counted, the same item and amount in whichever slot, and each that is matched uses one up.
 */
class OmissionCountTest {
    /** A piece as the game has one: its item, its amount and the slot it lies in. */
    private record Piece(String item, int amount, int slot) {
    }

    private static final Piece BROKEN = new Piece("broken", 2, 3);
    private static final Piece EQUAL_ELSEWHERE = new Piece("broken", 2, 7);
    private static final Piece OTHER = new Piece("bread", 2, 4);

    private final OmissionCount<Piece> count =
            new OmissionCount<>((a, b) -> a.item().equals(b.item()) && a.amount() == b.amount());

    @Test
    void atFirstEveryPieceCountsAsHeld() {
        assertEquals(List.of(), count.pieces());
        assertFalse(count.useUp(BROKEN));
    }

    /** Fails with a set in place of the count, and without the {@code from.remove(index)}. */
    @Test
    void eachThatIsMatchedUsesOneUpInWhicheverSlotItLies() {
        count.replaceWith(List.of(BROKEN));
        assertTrue(count.useUp(EQUAL_ELSEWHERE));
        assertFalse(count.useUp(BROKEN));

        count.replaceWith(List.of(BROKEN, EQUAL_ELSEWHERE));
        assertTrue(count.useUp(BROKEN));
        assertTrue(count.useUp(BROKEN));
        assertFalse(count.useUp(BROKEN));
    }

    @Test
    void anotherAmountOrAnotherItemUsesNothingUp() {
        count.replaceWith(List.of(BROKEN));
        assertFalse(count.useUp(new Piece("broken", 1, 3)), "half of it");
        assertFalse(count.useUp(OTHER));
        assertEquals(List.of(BROKEN), count.pieces());
    }

    @Test
    void aReplacementAddsNothingToWhatWasThere() {
        count.replaceWith(List.of(BROKEN));
        count.replaceWith(List.of(BROKEN));
        assertEquals(List.of(BROKEN), count.pieces());
        count.replaceWith(List.of());
        assertEquals(List.of(), count.pieces());
    }

    /** Fails if a cut matches one piece twice, or ever adds one. */
    @Test
    void aCutLeavesTheSmallerNumberOfEachKind() {
        count.replaceWith(List.of(BROKEN, BROKEN, OTHER));
        count.cutTo(List.of(EQUAL_ELSEWHERE));
        assertEquals(List.of(BROKEN), count.pieces());
        count.cutTo(List.of(BROKEN, BROKEN, OTHER));
        assertEquals(List.of(BROKEN), count.pieces());
        count.cutTo(List.of());
        assertEquals(List.of(), count.pieces());
    }
}
