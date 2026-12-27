package dev.hallonia.spike.core;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import org.junit.jupiter.api.Test;

/** Expectations: PutBack Javadoc (each place on its own; judged by what it reads as afterwards; every failure told). */
class PutBackTest {
    /** A place that counts its writes and can refuse one, or take it and throw, or refuse to be read. */
    private static final class Slot {
        private String holds;
        private int writes;
        private RuntimeException refuses;
        private RuntimeException throwsAfterWriting;
        private RuntimeException unreadable;

        Slot(String holds) {
            this.holds = holds;
        }

        PutBack.Place<String> as(String name) {
            return new PutBack.Place<>(name, holds, this::read, this::write, Objects::equals);
        }

        private String read() {
            if (unreadable != null) {
                throw unreadable;
            }
            return holds;
        }

        private void write(String item) {
            writes++;
            if (refuses != null) {
                throw refuses;
            }
            holds = item;
            if (throwsAfterWriting != null) {
                throw throwsAfterWriting;
            }
        }
    }

    @Test
    void whatChangedIsPutBackAndWhatDidNotIsNotWritten() {
        Slot changed = new Slot("3 dirt");
        Slot emptyBefore = new Slot(null);
        Slot same = new Slot("5 logs");
        PutBack undo = new PutBack(List.of(changed.as("a"), emptyBefore.as("b"), same.as("c")));
        changed.holds = null;
        emptyBefore.holds = "3 dirt";
        undo.run();
        assertEquals("3 dirt", changed.holds);
        assertEquals(null, emptyBefore.holds);
        assertEquals(0, same.writes);
    }

    @Test
    void aPlaceThatCannotBePutBackDoesNotStopTheNextAndEachIsTold() {
        Slot first = new Slot("3 dirt");
        Slot second = new Slot("5 logs");
        Slot third = new Slot("1 axe");
        PutBack undo = new PutBack(List.of(first.as("a"), second.as("b"), third.as("c")));
        first.holds = "1 dirt";
        second.holds = null;
        third.holds = null;
        first.refuses = new IllegalStateException("write of a");
        third.refuses = new IllegalStateException("write of c");
        IllegalStateException out = assertThrows(IllegalStateException.class, undo::run);
        assertEquals("5 logs", second.holds);
        assertEquals("a could not be put back: it held 3 dirt and now holds 1 dirt", out.getMessage());
        assertSame(first.refuses, out.getCause());
        assertEquals(1, out.getSuppressed().length);
        assertSame(third.refuses, out.getSuppressed()[0].getCause());
    }

    @Test
    void aWriteThatPutsItBackAndThenThrowsHasPutItBack() {
        Slot slot = new Slot("3 dirt");
        PutBack undo = new PutBack(List.of(slot.as("a")));
        slot.holds = null;
        slot.throwsAfterWriting = new IllegalStateException("write");
        assertDoesNotThrow(undo::run);
        assertEquals("3 dirt", slot.holds);
    }

    @Test
    void aWriteThatDoesNothingAndDoesNotThrowIsAFailure() {
        List<String> written = new ArrayList<>();
        PutBack.Place<String> deaf = new PutBack.Place<>("a", "3 dirt", () -> "gone", written::add, Objects::equals);
        PutBack undo = new PutBack(List.of(deaf));
        IllegalStateException out = assertThrows(IllegalStateException.class, undo::run);
        assertEquals(List.of("3 dirt"), written);
        assertEquals("a could not be put back: it held 3 dirt and now holds gone", out.getMessage());
    }

    @Test
    void aPlaceThatCannotBeReadIsWrittenAndTold() {
        Slot slot = new Slot("3 dirt");
        PutBack undo = new PutBack(List.of(slot.as("a")));
        slot.holds = null;
        slot.unreadable = new IllegalStateException("read");
        IllegalStateException out = assertThrows(IllegalStateException.class, undo::run);
        assertEquals("3 dirt", slot.holds);
        assertEquals("a could not be put back: it held 3 dirt and now holds what cannot be read", out.getMessage());
    }

    @Test
    void theUndoOfTwoSetsOfPlacesPutsBothBack() {
        Slot here = new Slot("3 dirt");
        Slot there = new Slot(null);
        PutBack undo = new PutBack(List.of(here.as("a"))).and(new PutBack(List.of(there.as("b"))));
        here.holds = null;
        there.holds = "3 dirt";
        undo.run();
        assertEquals("3 dirt", here.holds);
        assertEquals(null, there.holds);
    }
}
