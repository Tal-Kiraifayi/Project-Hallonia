package dev.hallonia.spike.core;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.hallonia.spike.core.SlotExchange.Outcome;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import org.junit.jupiter.api.Test;

/** Expectations: SlotExchange Javadoc (both or neither, each written once, the answer is what the places then hold). */
class SlotExchangeTest {
    /** A place whose nth write (from 1) can throw before it takes, throw after it took, or not take in silence. */
    private static final class Slot implements SlotExchange.Place<String> {
        private String held;
        private final List<Integer> throwBefore = new ArrayList<>();
        private final List<Integer> throwAfter = new ArrayList<>();
        private final List<Integer> silent = new ArrayList<>();
        private boolean unreadable;
        /** The place cannot be read after its nth write (0: never). */
        private int unreadableAfter;
        /** What an empty place reads as: the game's off hand gives an empty stack where a slot gives null. */
        private String emptyReadsAs;
        private int writes;

        Slot(String held) {
            this.held = held;
        }

        @Override
        public String now() {
            if (unreadable) {
                throw new IllegalStateException("cannot be read");
            }
            return held == null ? emptyReadsAs : held;
        }

        @Override
        public void put(String item) {
            writes++;
            if (throwBefore.contains(writes)) {
                throw new IllegalStateException("write " + writes);
            }
            if (!silent.contains(writes)) {
                held = item;
            }
            if (writes == unreadableAfter) {
                unreadable = true;
            }
            if (throwAfter.contains(writes)) {
                throw new IllegalStateException("after write " + writes);
            }
        }
    }

    private final Slot pack = new Slot("X");
    private final Slot hotbar = new Slot("Y");

    private Outcome exchange() {
        return SlotExchange.make(pack, pack.held, hotbar, hotbar.held, Objects::equals);
    }

    private void holds(String inPack, String inHotbar) {
        assertEquals(inPack, pack.held, "pack");
        assertEquals(inHotbar, hotbar.held, "hotbar");
    }

    @Test
    void eachPlaceGetsWhatTheOtherHeldWithOneWriteEach() {
        assertEquals(Outcome.EXCHANGED, exchange());
        holds("Y", "X");
        assertEquals(1, pack.writes);
        assertEquals(1, hotbar.writes);
    }

    @Test
    void anEmptySideIsExchangedLikeAnyOther() {
        hotbar.held = null;
        assertEquals(Outcome.EXCHANGED, exchange());
        holds(null, "X");
    }

    @Test
    void theCallersOwnRuleSaysWhatIsTheSame() {
        hotbar.held = null;
        pack.emptyReadsAs = "";
        assertEquals(Outcome.EXCHANGED, SlotExchange.make(pack, "X", hotbar, null,
                (one, other) -> Objects.equals("".equals(one) ? null : one, "".equals(other) ? null : other)));
        holds(null, "X");
    }

    @Test
    void aFirstWriteThatThrowsLeavesTheSecondUntouchedAndBothAsTheyWere() {
        pack.throwBefore.add(1);
        assertEquals(Outcome.UNDONE, exchange());
        holds("X", "Y");
        assertEquals(1, hotbar.writes, "the undo's write only");
    }

    @Test
    void aSecondWriteThatThrowsPutsTheFirstBack() {
        hotbar.throwBefore.add(1);
        assertEquals(Outcome.UNDONE, exchange());
        holds("X", "Y");
    }

    @Test
    void aWriteThatDidNotTakeWithoutAThrowIsUndone() {
        hotbar.silent.add(1);
        assertEquals(Outcome.UNDONE, exchange());
        holds("X", "Y");
    }

    @Test
    void aSecondWriteThatTookAndThenThrewIsAnExchangeAllTheSame() {
        hotbar.throwAfter.add(1);
        assertEquals(Outcome.EXCHANGED, exchange());
        holds("Y", "X");
        assertEquals(1, pack.writes);
    }

    @Test
    void anUndoThatThrowsAtOnePlaceStillPutsTheOtherBackAndIsNotKnown() {
        pack.throwAfter.add(1);
        pack.throwBefore.add(2);
        assertEquals(Outcome.UNKNOWN, exchange());
        holds("Y", "Y");
        assertEquals(1, hotbar.writes, "the other place's undo was tried though the first one's threw");
    }

    @Test
    void anUndoThatThrowsWhereNothingHadChangedIsStillAsItWas() {
        hotbar.throwBefore.addAll(List.of(1, 2));
        assertEquals(Outcome.UNDONE, exchange());
        holds("X", "Y");
    }

    @Test
    void aPlaceThatCannotBeReadAfterTwoGoodWritesIsNotKnownAndNothingMoreIsWritten() {
        hotbar.unreadableAfter = 1;
        assertEquals(Outcome.UNKNOWN, exchange());
        assertEquals("Y", pack.held);
        assertEquals(1, pack.writes, "no undo of the pack");
        assertEquals(1, hotbar.writes, "no undo of the hotbar");
    }

    @Test
    void aPlaceThatCannotBeReadAtAllIsNotKnownAndNothingMoreIsWritten() {
        hotbar.unreadable = true;
        assertEquals(Outcome.UNKNOWN, exchange());
        assertEquals(1, pack.writes);
        assertEquals(1, hotbar.writes);
    }

    @Test
    void aWriteThatFailsAndWhoseUndoFailsLeavingBothAsXIsNotKnown() {
        pack.silent.add(1);
        hotbar.throwBefore.add(2);
        assertEquals(Outcome.UNKNOWN, exchange());
        holds("X", "X");
    }

    private Outcome exchangeOf(ItemMoves moves) {
        return SlotExchange.make(moves, "the exchange", pack, "X", hotbar, "Y", Objects::equals);
    }

    @Test
    void itemsAreNotInDoubtOnceAnExchangeIsMadeOrUndone() {
        ItemMoves moves = new ItemMoves();
        assertEquals(Outcome.EXCHANGED, exchangeOf(moves));
        assertFalse(moves.inDoubt(), "made");
        Slot refuses = new Slot("X");
        refuses.throwBefore.add(1);
        assertEquals(Outcome.UNDONE,
                SlotExchange.make(moves, "the exchange", refuses, "X", new Slot("Y"), "Y", Objects::equals));
        assertFalse(moves.inDoubt(), "undone");
    }

    @Test
    void itemsAreInDoubtIfWhereTheyAreIsNotKnown() {
        ItemMoves moves = new ItemMoves();
        hotbar.unreadableAfter = 1;
        assertEquals(Outcome.UNKNOWN, exchangeOf(moves));
        assertTrue(moves.inDoubt());
    }

    @Test
    void anErrorBetweenTheTwoWritesPutsItemsInDoubtAndGoesOn() {
        ItemMoves moves = new ItemMoves();
        Error error = new AssertionError("second write");
        SlotExchange.Place<String> fails = new SlotExchange.Place<>() {
            @Override
            public String now() {
                return "Y";
            }

            @Override
            public void put(String item) {
                throw error;
            }
        };
        assertSame(error, assertThrows(AssertionError.class,
                () -> SlotExchange.make(moves, "the exchange", pack, "X", fails, "Y", Objects::equals)));
        assertTrue(moves.inDoubt());
    }
}
