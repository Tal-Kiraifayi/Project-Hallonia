package dev.hallonia.spike.core;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;

/**
 * Expectations: GiveBack Javadoc (the give back runs once, only if the put throws; the first throw goes on; an undo that
 * throws too is a result of its own; a write that cannot be taken back is read back when it throws).
 */
class GiveBackTest {
    @Test
    void aPutThatWorksNeedsNoGiveBack() {
        AtomicInteger puts = new AtomicInteger();
        AtomicInteger givenBack = new AtomicInteger();
        GiveBack.run(puts::incrementAndGet, givenBack::incrementAndGet);
        assertEquals(1, puts.get());
        assertEquals(0, givenBack.get());
    }

    @Test
    void aPutThatThrowsIsGivenBackOnceAndTheSameThrowGoesOn() {
        AtomicInteger givenBack = new AtomicInteger();
        IllegalStateException first = new IllegalStateException("put");
        IllegalStateException out = assertThrows(IllegalStateException.class, () -> GiveBack.run(() -> {
            throw first;
        }, givenBack::incrementAndGet));
        assertSame(first, out);
        assertEquals(1, givenBack.get());
        assertEquals(0, out.getSuppressed().length);
    }

    @Test
    void aPutThatThrowsAnErrorIsGivenBackTooAndTheErrorGoesOn() {
        AtomicInteger givenBack = new AtomicInteger();
        Error first = new AssertionError("put");
        Error out = assertThrows(AssertionError.class, () -> GiveBack.run(() -> {
            throw first;
        }, givenBack::incrementAndGet));
        assertSame(first, out);
        assertEquals(1, givenBack.get());
    }

    @Test
    void aGiveBackThatThrowsAnErrorIsAFailedUndoToo() {
        IllegalStateException first = new IllegalStateException("put");
        Error second = new AssertionError("give back");
        GiveBack.UndoFailed out = assertThrows(GiveBack.UndoFailed.class, () -> GiveBack.run(() -> {
            throw first;
        }, () -> {
            throw second;
        }));
        assertSame(first, out.getCause());
        assertSame(second, out.undoThrew());
    }

    @Test
    void aGiveBackThatThrowsTooIsItsOwnResultWithBothThrowsInIt() {
        IllegalStateException first = new IllegalStateException("put");
        IllegalArgumentException second = new IllegalArgumentException("give back");
        GiveBack.UndoFailed out = assertThrows(GiveBack.UndoFailed.class, () -> GiveBack.run(() -> {
            throw first;
        }, () -> {
            throw second;
        }));
        assertSame(first, out.getCause());
        assertSame(second, out.undoThrew());
        assertArrayEquals(new Throwable[] {second}, out.getSuppressed());
    }

    @Test
    void aPutAndAGiveBackThatThrowTheSameObjectAreStillAFailedUndo() {
        IllegalStateException same = new IllegalStateException("one object for both");
        GiveBack.UndoFailed out = assertThrows(GiveBack.UndoFailed.class, () -> GiveBack.run(() -> {
            throw same;
        }, () -> {
            throw same;
        }));
        assertSame(same, out.getCause());
        assertSame(same, out.undoThrew());
    }

    @Test
    void aWriteThatWorksIsNotReadBack() {
        AtomicInteger writes = new AtomicInteger();
        AtomicInteger reads = new AtomicInteger();
        TickParts late = new TickParts();
        GiveBack.write(writes::incrementAndGet, () -> reads.incrementAndGet() > 0, late);
        assertEquals(1, writes.get());
        assertEquals(0, reads.get());
        late.finish();
    }

    @Test
    void aWriteThatThrewBeforeItTookEffectThrowsOn() {
        IllegalStateException refused = new IllegalStateException("write");
        TickParts late = new TickParts();
        IllegalStateException out = assertThrows(IllegalStateException.class, () -> GiveBack.write(() -> {
            throw refused;
        }, () -> false, late));
        assertSame(refused, out);
        late.finish();
    }

    @Test
    void aWriteThatTookEffectAndThrewIsDoneAndItsThrowComesLate() {
        IllegalStateException afterwards = new IllegalStateException("write");
        TickParts late = new TickParts();
        GiveBack.write(() -> {
            throw afterwards;
        }, () -> true, late);
        assertSame(afterwards, assertThrows(IllegalStateException.class, late::finish));
    }

    @Test
    void aWriteThatThrewAtAPlaceThatCannotBeReadThrowsOn() {
        IllegalStateException refused = new IllegalStateException("write");
        IllegalStateException out = assertThrows(IllegalStateException.class, () -> GiveBack.write(() -> {
            throw refused;
        }, () -> {
            throw new IllegalArgumentException("read");
        }, new TickParts()));
        assertSame(refused, out);
    }
}
