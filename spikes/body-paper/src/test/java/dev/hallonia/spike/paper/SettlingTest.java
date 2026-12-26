package dev.hallonia.spike.paper;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

import dev.hallonia.spike.paper.Settling.Verdict;
import java.util.concurrent.atomic.AtomicBoolean;
import org.junit.jupiter.api.Test;

class SettlingTest {
    @Test
    void waitsBeforeTheMinimumWithoutAskingIfTheChunksAreReady() {
        AtomicBoolean asked = new AtomicBoolean();

        Verdict verdict = Settling.at(59, () -> asked.getAndSet(true), 60, 600);

        assertEquals(Verdict.WAIT, verdict);
        assertFalse(asked.get());
    }

    @Test
    void startsAtTheMinimumWhenTheChunksAreReady() {
        assertEquals(Verdict.START, Settling.at(60, () -> true, 60, 600));
    }

    @Test
    void keepsWaitingPastTheMinimumWhileTheChunksAreNotReady() {
        assertEquals(Verdict.WAIT, Settling.at(61, () -> false, 60, 600));
        assertEquals(Verdict.WAIT, Settling.at(599, () -> false, 60, 600));
    }

    @Test
    void givesUpAtTheLimitWhenTheyAreStillNotReadyButStartsIfTheyAre() {
        assertEquals(Verdict.GIVE_UP, Settling.at(600, () -> false, 60, 600));
        assertEquals(Verdict.START, Settling.at(600, () -> true, 60, 600));
    }
}
