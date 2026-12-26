package dev.hallonia.spike.paper;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.hallonia.spike.paper.Settling.Verdict;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.IntPredicate;
import org.junit.jupiter.api.Test;

class SettlingTest {
    private static final int MINIMUM = 60;
    private static final int LIMIT = 600;

    private static Settling forcedAtTick(int serverTick) {
        Settling settling = new Settling(MINIMUM, LIMIT);
        settling.forcedAt(serverTick);
        return settling;
    }

    @Test
    void waitsWhileItIsNotForced() {
        assertEquals(Verdict.WAIT, new Settling(MINIMUM, LIMIT).at(1000, true, () -> true));
    }

    @Test
    void waitsBeforeTheMinimumWithoutAskingIfTheChunksAreReady() {
        AtomicBoolean asked = new AtomicBoolean();

        assertEquals(Verdict.WAIT, forcedAtTick(1).at(59, true, () -> asked.getAndSet(true)));
        assertFalse(asked.get());
    }

    @Test
    void startsAtTheMinimumWhenTheChunksAreReady() {
        Settling settling = forcedAtTick(101);

        assertEquals(Verdict.START, settling.at(160, true, () -> true));
        assertTrue(settling.hasStarted());
        assertEquals(60, settling.waited());
        assertEquals(1, settling.checkTick(161));
    }

    @Test
    void startsOnTheTickItsChunksAreReadyWhenThatIsLater() {
        Settling settling = forcedAtTick(1);

        assertEquals(Verdict.WAIT, settling.at(60, true, () -> false));
        assertEquals(Verdict.WAIT, settling.at(82, true, () -> false));
        assertEquals(-1, settling.waited());
        assertEquals(Verdict.START, settling.at(83, true, () -> true));
        assertEquals(83, settling.waited());
    }

    @Test
    void givesUpAtTheLimitWhenItIsNotReadyButStartsIfItIs() {
        assertEquals(Verdict.WAIT, forcedAtTick(1).at(599, true, () -> false));
        assertEquals(Verdict.GIVE_UP, forcedAtTick(1).at(600, true, () -> false));
        assertEquals(Verdict.START, forcedAtTick(1).at(600, true, () -> true));
    }

    @Test
    void waitsForTheOnesBeforeItWithoutAskingEvenPastTheLimit() {
        AtomicBoolean asked = new AtomicBoolean();

        assertEquals(Verdict.WAIT, forcedAtTick(1).at(601, false, () -> asked.getAndSet(true)));
        assertFalse(asked.get());
    }

    @Test
    void aThrowWhenAskedGoesToTheCallerAndItHasNotStarted() {
        Settling settling = forcedAtTick(1);

        assertThrows(IllegalStateException.class, () -> settling.at(60, true, () -> {
            throw new IllegalStateException("probe");
        }));
        assertFalse(settling.hasStarted());
    }

    @Test
    void oneReadyBeforeAnEarlierOneStartsAfterItInTheListsOrder() {
        List<Integer> started = started(tick -> tick >= 75, tick -> true, tick -> true);

        assertEquals(List.of(0, 75, 1, 75, 2, 75), started);
    }

    @Test
    void oneThatIsNeverReadyIsGivenUpOnAndTheNextOnesThenStart() {
        List<Integer> started = started(tick -> true, tick -> false, tick -> true);

        assertEquals(List.of(0, 60, 2, 600), started);
    }

    /** All forced in at tick 1 and run as the run does it: index and tick of each start, in the order they came. */
    private static List<Integer> started(IntPredicate... readyAt) {
        List<Settling> arenas = new ArrayList<>();
        for (int i = 0; i < readyAt.length; i++) {
            arenas.add(forcedAtTick(1));
        }
        List<Integer> started = new ArrayList<>();
        boolean[] over = new boolean[readyAt.length];
        for (int tick = 1; tick <= LIMIT; tick++) {
            boolean allBefore = true;
            for (int i = 0; i < readyAt.length; i++) {
                int now = tick;
                IntPredicate ready = readyAt[i];
                if (!over[i]) {
                    Verdict verdict = arenas.get(i).at(tick, allBefore, () -> ready.test(now));
                    over[i] = verdict != Verdict.WAIT;
                    if (verdict == Verdict.START) {
                        started.addAll(List.of(i, tick));
                    }
                }
                allBefore &= over[i];
            }
        }
        return started;
    }
}
