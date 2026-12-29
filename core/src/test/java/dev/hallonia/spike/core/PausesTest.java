package dev.hallonia.spike.core;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.function.BooleanSupplier;
import org.junit.jupiter.api.Test;

/** Issue 511: "After the ask look again: ... the job still running." A pause inside the ask is seen after it. */
class PausesTest {
    @Test
    void withNoPauseTheJobIsStillRunning() {
        assertFalse(new Pauses().sinceNow().getAsBoolean());
    }

    @Test
    void aPauseMeanwhileIsSeen() {
        Pauses pauses = new Pauses();
        BooleanSupplier paused = pauses.sinceNow();
        pauses.note();
        assertTrue(paused.getAsBoolean());
    }

    /** A job set aside and taken up again before the look is still not the job that asked. */
    @Test
    void twoPausesMeanwhileAreSeenToo() {
        Pauses pauses = new Pauses();
        BooleanSupplier paused = pauses.sinceNow();
        pauses.note();
        pauses.note();
        assertTrue(paused.getAsBoolean());
    }

    /** Catches a flag that is never cleared: a pause before the question says nothing of the question. */
    @Test
    void aPauseBeforeDoesNotCount() {
        Pauses pauses = new Pauses();
        pauses.note();
        assertFalse(pauses.sinceNow().getAsBoolean());
    }
}
