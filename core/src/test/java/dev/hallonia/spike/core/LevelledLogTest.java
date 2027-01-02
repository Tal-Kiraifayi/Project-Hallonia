package dev.hallonia.spike.core;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * The levels of a server's log. Expectations: an error's line is seen where information is filtered out, and install.md
 * promises the stack trace of an unknown error, so a trouble reaches the log with what was thrown.
 */
class LevelledLogTest {
    private final List<String> logged = new ArrayList<>();
    private final SessionLog log = new LevelledLog(line -> logged.add("information " + line),
            line -> logged.add("warning " + line), (line, threw) -> logged.add("error " + line + " with " + threw));
    private final IllegalStateException threw = new IllegalStateException("staged");

    @Test
    void anErrorsLineIsAWarning() {
        log.line(KnownError.BODY_REFUSED.line());
        log.accept(KnownError.unknownLine("joining", threw));
        assertEquals(List.of("warning " + KnownError.BODY_REFUSED.line(),
                "warning " + KnownError.unknownLine("joining", threw)), logged);
    }

    @Test
    void anyOtherLineIsInformation() {
        log.line("P|Wren|body spawned");
        assertEquals(List.of("information P|Wren|body spawned"), logged);
    }

    @Test
    void aTroubleIsAnErrorWithWhatWasThrown() {
        log.trouble("P|Wren|its tick threw", threw);
        assertEquals(List.of("error P|Wren|its tick threw with java.lang.IllegalStateException: staged"), logged);
    }

    @Test
    void theWordsOfASessionPassAnEventAndATroubleOnWithTheirPrefix() {
        SessionLog events = new SessionWords("Wren", "P|", name -> name).linesTo(log);
        events.line("body spawned");
        events.line(KnownError.BODY_REFUSED.line());
        events.trouble("the return threw again", threw);
        assertEquals(List.of("information P|Wren|body spawned", "warning " + KnownError.BODY_REFUSED.line(),
                "error P|Wren|the return threw again with java.lang.IllegalStateException: staged"), logged);
    }
}
