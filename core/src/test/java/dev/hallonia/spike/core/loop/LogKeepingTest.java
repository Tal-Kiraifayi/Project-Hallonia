package dev.hallonia.spike.core.loop;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * The decision log's day files and how long they are kept (loop contract, section 5): one file a day, named for the UTC
 * date of a line's {@code t}; files older than {@code ai-loop.log-days} days deleted when the loop starts, 0 keeping
 * every file; a name not of the log's own form never touched. The clock is passed in as the day the loop starts.
 */
class LogKeepingTest {
    private static final LocalDate TODAY = LocalDate.of(2026, 12, 8);

    @Test
    void aLineGoesToTheFileOfTheUtcDateOfItsTime() {
        assertEquals("2026-12-08.jsonl", LogKeeping.fileName(Instant.parse("2026-12-08T00:00:00.000Z")));
        assertEquals("2026-12-08.jsonl", LogKeeping.fileName(Instant.parse("2026-12-08T23:59:59.999Z")));
        assertEquals("2026-12-09.jsonl", LogKeeping.fileName(Instant.parse("2026-12-09T00:00:00.000Z")));
        assertEquals("2027-01-01.jsonl", LogKeeping.fileName(Instant.parse("2027-01-01T05:30:00.000Z")));
    }

    @Test
    void withThirtyDaysAFileOf30DaysAgoIsKeptAndOneOf31DaysAgoGoes() {
        List<String> names = List.of("2026-11-07.jsonl", "2026-11-08.jsonl", "2026-12-08.jsonl", "2026-10-01.jsonl");
        assertEquals(List.of("2026-10-01.jsonl", "2026-11-07.jsonl"), LogKeeping.toDelete(names, TODAY, 30));
    }

    @Test
    void withOneDayYesterdaysFileIsKeptAndTheDayBeforeGoes() {
        List<String> names = List.of("2026-12-06.jsonl", "2026-12-07.jsonl", "2026-12-08.jsonl");
        assertEquals(List.of("2026-12-06.jsonl"), LogKeeping.toDelete(names, TODAY, 1));
    }

    @Test
    void zeroKeepsEveryFile() {
        assertEquals(List.of(), LogKeeping.toDelete(List.of("2000-01-01.jsonl", "2026-11-07.jsonl"), TODAY, 0));
    }

    @Test
    void aFileDatedAfterTodayIsKept() {
        assertEquals(List.of(), LogKeeping.toDelete(List.of("2026-12-09.jsonl", "2027-06-01.jsonl"), TODAY, 30));
    }

    @Test
    void onlyNamesOfTheLogsOwnFormAreTouched() {
        List<String> others = List.of("notes.txt", "2026-01-01.jsonl.bak", "2026-01-01.json", "2026-1-01.jsonl",
                "2026-02-30.jsonl", "2026-13-01.jsonl", "x2026-01-01.jsonl", "2026-01-01.JSONL", "readme",
                "2026-01-01 .jsonl");
        assertEquals(List.of(), LogKeeping.toDelete(others, TODAY, 30));
        assertEquals(List.of("2026-01-01.jsonl"),
                LogKeeping.toDelete(List.of("notes.txt", "2026-01-01.jsonl", "2026-02-30.jsonl"), TODAY, 30));
    }

    @Test
    void theNameOfADayFileReadsBackAsItsDay() {
        assertEquals(java.util.Optional.of(LocalDate.of(2024, 2, 29)), LogKeeping.dayOf("2024-02-29.jsonl"));
        assertEquals(java.util.Optional.empty(), LogKeeping.dayOf("2025-02-29.jsonl"));
    }
}
