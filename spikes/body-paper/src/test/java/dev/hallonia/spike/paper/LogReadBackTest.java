package dev.hallonia.spike.paper;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.fail;

import dev.hallonia.spike.core.loop.DecisionLines;
import dev.hallonia.spike.core.loop.DecisionLogFile;
import dev.hallonia.spike.core.loop.DiaryReader;
import dev.hallonia.spike.paper.transport.GsonJson;
import java.io.IOException;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** The decision log's own lines, written by the plugin's JSON writer and read back as the Book of Life does. */
class LogReadBackTest {
    private static final String KEY = "00000000-0000-4000-8000-00000000000a";
    private static final Instant FIRST = Instant.parse("2026-12-30T20:55:10.123Z");

    @TempDir
    private Path data;

    /** The reader finds whose a line is by the writer's own form, and is not taken in by a text within a line. */
    @Test
    void theFirstDayIsThatOfTheFirstLineAboutTheCompanion() throws IOException {
        DecisionLogFile log = DecisionLogFile.in(data, new GsonJson(), warning -> fail(warning));
        log.append(DecisionLines.clientConnected(FIRST, null,
                Map.of("name", "\"companion\":\"somebody\"", "version", "\"companion\":\"" + KEY + "\"")));
        log.append(DecisionLines.companionMade(FIRST.plus(Duration.ofDays(1)), KEY, DecisionLines.Made.JOINED));
        log.close();
        DiaryReader reader = new DiaryReader(log.folder(), new GsonJson()::parse);
        assertEquals(Optional.of(LocalDate.of(2026, 12, 31)), reader.firstDay(KEY));
        assertEquals(Optional.empty(), reader.firstDay("somebody"));
        assertEquals(1, reader.newest(KEY, line -> true, found -> false).lines().size());
    }
}
