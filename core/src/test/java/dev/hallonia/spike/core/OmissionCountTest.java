package dev.hallonia.spike.core;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * Expectations: the stored-record page, section 3 (a piece whose bytes can't be made) and group 5 of section 10.5: a
 * good write says how many of each it left out, each that goes out uses one up, only the next good write fills the
 * count.
 */
class OmissionCountTest {
    /** A piece as the game has one: its item, its amount and the slot it lies in. */
    private record Piece(String item, int amount, int slot) {
    }

    private static final Piece BROKEN = new Piece("broken", 2, 3);
    private static final Piece EQUAL_ELSEWHERE = new Piece("broken", 2, 7);

    private final OmissionCount<Piece> count =
            new OmissionCount<>((a, b) -> a.item().equals(b.item()) && a.amount() == b.amount());

    @Test
    void beforeAnyGoodWriteEveryPieceCountsAsHeld() {
        assertFalse(count.isLeftOut(BROKEN));
        assertFalse(count.goesOut(BROKEN));
    }

    @Test
    void ofTwoEqualPiecesWithOneLeftOutOnlyOneGoesOut() {
        count.goodWriteLeftOut(List.of(BROKEN));
        assertTrue(count.goesOut(EQUAL_ELSEWHERE), "the same item and amount, in whichever slot");
        assertFalse(count.isLeftOut(BROKEN));
        assertFalse(count.goesOut(BROKEN), "a set in place of the count would let the second out");
    }

    @Test
    void ofTwoEqualPiecesBothLeftOutBothGoOut() {
        count.goodWriteLeftOut(List.of(BROKEN, EQUAL_ELSEWHERE));
        assertTrue(count.goesOut(BROKEN));
        assertTrue(count.goesOut(EQUAL_ELSEWHERE));
        assertFalse(count.goesOut(BROKEN));
    }

    @Test
    void theNextGoodWriteFillsTheCountAnewAndAddsNothingToTheOld() {
        count.goodWriteLeftOut(List.of(BROKEN));
        assertTrue(count.goesOut(BROKEN));
        count.goodWriteLeftOut(List.of(BROKEN));
        count.goodWriteLeftOut(List.of(BROKEN));
        assertTrue(count.goesOut(BROKEN));
        assertFalse(count.goesOut(BROKEN));
    }

    @Test
    void aGoodWriteThatLeftNothingOutEmptiesTheCount() {
        count.goodWriteLeftOut(List.of(BROKEN));
        count.goodWriteLeftOut(List.of());
        assertFalse(count.isLeftOut(BROKEN));
    }

    @Test
    void anotherAmountOrAnotherItemCountsAsHeldAndUsesNothingUp() {
        count.goodWriteLeftOut(List.of(BROKEN));
        assertFalse(count.goesOut(new Piece("broken", 1, 3)), "half of it");
        assertFalse(count.goesOut(new Piece("bread", 2, 3)));
        assertTrue(count.isLeftOut(BROKEN));
    }
}
