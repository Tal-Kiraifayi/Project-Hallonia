package dev.hallonia.spike.core;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.Test;

/**
 * Expectations: the decision for issue 450 (Confirmed, the owner, 2026-12-27, "Yes, finish (Recommended)") that the
 * first move which neither worked nor could be undone stops every other of that companion: nothing is tried again,
 * it is told once, and at most that one move is wrong.
 */
class ItemMovesTest {
    private final ItemMoves moves = new ItemMoves();
    private final List<String> told = new ArrayList<>();

    /** A place that takes what is written once and then refuses every write. */
    private static PutBack.Place<String> stuck(String name, AtomicReference<String> holds) {
        return new PutBack.Place<>(name, holds.get(), holds::get, item -> {
            throw new IllegalStateException(name + " refuses");
        }, String::equals);
    }

    /** One move of 8 logs into two places that then cannot be put back. */
    private void moveThatCannotBeUndone() {
        AtomicReference<String> pack = new AtomicReference<>("nothing");
        AtomicReference<String> furnace = new AtomicReference<>("8 logs");
        PutBack undo = new PutBack(List.of(stuck("the pack", pack), stuck("the furnace", furnace)));
        moves.run("8 logs", () -> {
            pack.set("8 logs");
            furnace.set("5 logs");
            throw new IllegalStateException("the move threw");
        }, undo);
    }

    @Test
    void aMoveThatWorksOrIsUndoneLeavesNoDoubt() {
        moves.whenInDoubt(told::add);
        List<String> done = new ArrayList<>();
        moves.run("a log", () -> done.add("moved"), () -> done.add("undone"));
        IllegalStateException threw = new IllegalStateException("the move threw");
        assertSame(threw, assertThrows(IllegalStateException.class, () -> moves.run("a log", () -> {
            throw threw;
        }, () -> done.add("undone"))));
        moves.run("a log", () -> done.add("moved again"), () -> done.add("undone again"));
        assertEquals(List.of("moved", "undone", "moved again"), done);
        assertFalse(moves.inDoubt());
        assertEquals(List.of(), told);
    }

    @Test
    void theFirstMoveThatCannotBeUndoneIsToldOnceWithWhatEachPlaceHeldAndHolds() {
        moves.whenInDoubt(told::add);
        assertThrows(GiveBack.UndoFailed.class, this::moveThatCannotBeUndone);
        assertTrue(moves.inDoubt());
        assertEquals(1, told.size());
        String line = told.getFirst();
        assertTrue(line.startsWith("items are in doubt, nothing is moved any more: 8 logs threw "), line);
        assertTrue(line.contains("the pack could not be put back: it held nothing and now holds 8 logs"), line);
        assertTrue(line.contains("the furnace could not be put back: it held 8 logs and now holds 5 logs"), line);
    }

    @Test
    void noOtherMoveIsBegunAfterItAndNothingMoreIsTold() {
        moves.whenInDoubt(told::add);
        assertThrows(GiveBack.UndoFailed.class, this::moveThatCannotBeUndone);
        List<String> done = new ArrayList<>();
        assertThrows(IllegalStateException.class, () -> moves.run("a log", () -> done.add("moved"), () -> { }));
        assertThrows(IllegalStateException.class, () -> moves.run("a log", () -> done.add("moved")));
        assertEquals(List.of(), done);
        assertEquals(1, told.size());
    }

    @Test
    void whoeverIsToldMayThrowAndTheDoubtStands() {
        moves.whenInDoubt(line -> {
            throw new IllegalStateException("the log threw");
        });
        assertThrows(GiveBack.UndoFailed.class, this::moveThatCannotBeUndone);
        assertTrue(moves.inDoubt());
    }

    /** Whoever calls takes any other throw for a move that was undone, and gives the item out a second time. */
    @Test
    void whateverTheNoticeThrowsTheFailedUndoIsWhatGoesOutWithItBeside() {
        for (Throwable unheard : List.of(new IllegalStateException("the log threw"), new AssertionError("the log"))) {
            ItemMoves these = new ItemMoves();
            these.whenInDoubt(line -> throwIt(unheard));
            GiveBack.UndoFailed out = assertThrows(GiveBack.UndoFailed.class, () -> these.run("5 logs", () -> {
                throw new IllegalStateException("the move threw");
            }, () -> {
                throw new IllegalStateException("the undo threw");
            }));
            assertTrue(List.of(out.getSuppressed()).contains(unheard), "beside it: " + unheard);
            assertTrue(these.inDoubt());
        }
    }

    @Test
    void aThrowThatCannotBePutIntoWordsStillEndsInDoubtAndIsTold() {
        for (Throwable unsayable : List.of(new IllegalStateException("words"), new AssertionError("words"))) {
            ItemMoves these = new ItemMoves();
            List<String> heard = new ArrayList<>();
            these.whenInDoubt(heard::add);
            RuntimeException mute = new RuntimeException() {
                @Override
                public String getMessage() {
                    throwIt(unsayable);
                    return null;
                }
            };
            assertThrows(GiveBack.UndoFailed.class, () -> these.run("5 logs", () -> {
                throw mute;
            }, () -> {
                throw new IllegalStateException("the undo threw");
            }), "the move's throw has no words");
            ItemMoves others = new ItemMoves();
            others.whenInDoubt(heard::add);
            assertThrows(GiveBack.UndoFailed.class, () -> others.run("5 logs", () -> {
                throw new IllegalStateException("the move threw");
            }, () -> {
                throw mute;
            }), "the undo's throw has no words");
            assertTrue(these.inDoubt() && others.inDoubt());
            assertEquals(2, heard.size(), heard.toString());
            assertTrue(heard.stream().allMatch(line -> line.contains("in doubt") && line.contains("5 logs")),
                    heard.toString());
        }
    }

    @Test
    void anUnknownExchangeLetsNothingOfTheNoticeOut() {
        for (Throwable unheard : List.of(new IllegalStateException("the log threw"), new AssertionError("the log"))) {
            ItemMoves these = new ItemMoves();
            these.whenInDoubt(line -> throwIt(unheard));
            these.unknown("a key's exchange of slot 3");
            assertTrue(these.inDoubt());
        }
    }

    private static void throwIt(Throwable what) {
        if (what instanceof Error error) {
            throw error;
        }
        throw (RuntimeException) what;
    }

    /** A key's exchange that ended UNKNOWN: the same doubt as an undo that threw, told once, nothing moves after. */
    @Test
    void anUnknownExchangeLeavesItemsInDoubtAndIsToldOnce() {
        moves.whenInDoubt(told::add);
        moves.unknown("a key's exchange of slot 3");
        moves.unknown("a key's exchange of slot 4");
        assertTrue(moves.inDoubt());
        assertEquals(1, told.size());
        assertTrue(told.getFirst().contains("slot 3"));
        assertThrows(IllegalStateException.class, () -> moves.run("one more", () -> { }));
    }
}
