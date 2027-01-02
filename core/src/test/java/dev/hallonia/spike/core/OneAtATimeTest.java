package dev.hallonia.spike.core;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Queue;
import java.util.Set;
import org.junit.jupiter.api.Test;

/** One read of the log at a time on the server, whoever asks (LIM-37): the next begins once the one before is over. */
class OneAtATimeTest {
    private final Queue<Runnable> away = new ArrayDeque<>();
    private final Queue<Runnable> home = new ArrayDeque<>();
    private final List<String> done = new ArrayList<>();
    private final OneAtATime line = new OneAtATime(away::add, home::add);

    private boolean ask(Runnable work) {
        return line.run(() -> true, work, () -> done.add("dropped"));
    }

    private void oneIsOver() {
        away.remove().run();
        home.remove().run();
    }

    @Test
    void theNextBeginsOnlyOnceTheOneBeforeIsOver_inTheOrderAsked() {
        for (String who : List.of("first", "second", "third")) {
            ask(() -> done.add(who));
        }
        assertEquals(1, away.size());
        away.remove().run();
        assertEquals(0, away.size(), "the next is begun from home only");
        home.remove().run();
        assertEquals(1, away.size());
        away.remove().run();
        home.remove().run();
        away.remove().run();
        home.remove().run();
        assertEquals(List.of("first", "second", "third"), done);
        ask(() -> done.add("later"));
        assertEquals(1, away.size(), "nothing is under way any more");
    }

    @Test
    void oneThatThrowsDoesNotHoldUpTheNext() {
        ask(() -> {
            throw new AssertionError("staged");
        });
        ask(() -> done.add("next"));
        assertThrows(AssertionError.class, away.remove()::run);
        home.remove().run();
        away.remove().run();
        assertEquals(List.of("next"), done);
    }

    /** Issue 579: who asked may have left by the time their turn comes; the one behind them doesn't wait for it. */
    @Test
    void whatNobodyWantsAnyMoreIsDroppedWhenItsTurnComes_andTheNextBegins() {
        Set<String> here = new HashSet<>(Set.of("first", "gone", "last"));
        for (String who : List.of("first", "gone", "last")) {
            line.run(() -> here.contains(who), () -> done.add(who), () -> done.add(who + " dropped"));
        }
        here.remove("gone");
        assertEquals(List.of(), done);
        oneIsOver();
        assertEquals(List.of("first", "gone dropped"), done);
        oneIsOver();
        assertEquals(List.of("first", "gone dropped", "last"), done);
        assertEquals(0, away.size());
    }

    /** Issue 579: one under way and eight behind it; there is a place again once the next has begun. */
    @Test
    void noMoreThanEightWaitInLine() {
        for (int asked = 1; asked <= 9; asked++) {
            String who = "asker " + asked;
            assertTrue(ask(() -> done.add(who)), who);
        }
        assertFalse(ask(() -> done.add("one too many")));
        oneIsOver();
        assertTrue(ask(() -> done.add("asked again")));
        for (int left = 1; left <= 9; left++) {
            oneIsOver();
        }
        assertEquals(10, done.size());
        assertEquals("asked again", done.getLast());
        assertFalse(done.contains("one too many") || done.contains("dropped"), done.toString());
    }
}
