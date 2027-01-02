package dev.hallonia.spike.core;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;
import java.util.Queue;
import org.junit.jupiter.api.Test;

/** One read of the log at a time on the server, whoever asks (LIM-37): the next begins once the one before is over. */
class OneAtATimeTest {
    private final Queue<Runnable> away = new ArrayDeque<>();
    private final Queue<Runnable> home = new ArrayDeque<>();
    private final List<String> done = new ArrayList<>();
    private final OneAtATime line = new OneAtATime(away::add, home::add);

    @Test
    void theNextBeginsOnlyOnceTheOneBeforeIsOver_inTheOrderAsked() {
        for (String who : List.of("first", "second", "third")) {
            line.run(() -> done.add(who));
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
        line.run(() -> done.add("later"));
        assertEquals(1, away.size(), "nothing is under way any more");
    }

    @Test
    void oneThatThrowsDoesNotHoldUpTheNext() {
        line.run(() -> {
            throw new AssertionError("staged");
        });
        line.run(() -> done.add("next"));
        assertThrows(AssertionError.class, away.remove()::run);
        home.remove().run();
        away.remove().run();
        assertEquals(List.of("next"), done);
    }
}
