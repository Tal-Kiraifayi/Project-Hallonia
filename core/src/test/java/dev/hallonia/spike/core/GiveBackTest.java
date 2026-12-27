package dev.hallonia.spike.core;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;

/** Expectations: GiveBack Javadoc (the give back runs once, only if the put throws; the first throw goes on). */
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
    void aGiveBackThatThrowsTooIsKeptBesideTheFirstThrow() {
        IllegalStateException first = new IllegalStateException("put");
        IllegalArgumentException second = new IllegalArgumentException("give back");
        IllegalStateException out = assertThrows(IllegalStateException.class, () -> GiveBack.run(() -> {
            throw first;
        }, () -> {
            throw second;
        }));
        assertSame(first, out);
        assertArrayEquals(new Throwable[] {second}, out.getSuppressed());
    }

    @Test
    void aWriteAndAGiveBackThatThrowTheSameObjectStillThrowThatObject() {
        IllegalStateException same = new IllegalStateException("one object for both");
        IllegalStateException out = assertThrows(IllegalStateException.class, () -> GiveBack.run(() -> {
            throw same;
        }, () -> {
            throw same;
        }));
        assertSame(same, out);
        assertEquals(0, out.getSuppressed().length);
    }

    @Test
    void aCheckedGiveBackThatWorksLetsTheFirstThrowGoOn() {
        IllegalStateException first = new IllegalStateException("put");
        IllegalStateException out = assertThrows(IllegalStateException.class, () -> GiveBack.runChecked(() -> {
            throw first;
        }, () -> { }));
        assertSame(first, out);
    }

    @Test
    void aCheckedGiveBackThatThrowsIsItsOwnResultEvenForTheSameObject() {
        IllegalStateException same = new IllegalStateException("one object for both");
        GiveBack.UndoFailed out = assertThrows(GiveBack.UndoFailed.class, () -> GiveBack.runChecked(() -> {
            throw same;
        }, () -> {
            throw same;
        }));
        assertSame(same, out.getCause());
        assertSame(same, out.undoThrew());
    }

    @Test
    void aCheckedPutThatWorksNeedsNoGiveBack() {
        AtomicInteger givenBack = new AtomicInteger();
        GiveBack.runChecked(() -> { }, givenBack::incrementAndGet);
        assertEquals(0, givenBack.get());
    }
}
