package dev.hallonia.spike.core.loop;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * The backward read of the decision log. Expectations: the Book of Life's design, section 3 ("the server reads
 * backwards from the newest file, until the book is full"). A line here is {@code <companion>|<what>}, read by a reader
 * of the test's own that throws for a text with no bar, as a JSON reader does for a line cut off.
 */
class DiaryReaderTest {
    private static final String WREN = "wren-key";

    @TempDir
    private Path folder;

    private static Object parse(String text) {
        String[] parts = text.split("\\|");
        if (parts.length != 2) {
            throw new IllegalStateException("not whole: " + text.length());
        }
        return Map.of("companion", parts[0], "what", parts[1]);
    }

    private void day(String date, String... lines) throws IOException {
        Files.writeString(folder.resolve(date + ".jsonl"), String.join("\n", lines) + "\n", StandardCharsets.UTF_8);
    }

    private List<Object> newest(int most) throws IOException {
        return new DiaryReader(folder, DiaryReaderTest::parse)
                .newest(WREN, line -> !"unwanted".equals(line.get("what")), found -> found.size() == most).stream()
                .map(line -> line.get("what")).toList();
    }

    @Test
    void theNewestComeFirst_overTheDayFiles_ofThisCompanionOnly() throws IOException {
        day("2026-12-30", WREN + "|1", "other|x", WREN + "|2");
        day("2027-01-01", "other|" + WREN, WREN + "|3", WREN + "|unwanted", WREN + "|4");
        assertEquals(List.of("4", "3", "2", "1"), newest(10));
        assertEquals(List.of("4", "3", "2"), newest(3));
    }

    /** Nothing older is read once there are enough, in the same file or an older one. */
    @Test
    void readingStopsOnceThereAreEnough() throws IOException {
        day("2026-12-30", WREN + "|1");
        day("2027-01-01", WREN + "|2", WREN + "|3", WREN + "|4");
        List<String> read = new ArrayList<>();
        new DiaryReader(folder, text -> {
            read.add(text);
            return parse(text);
        }).newest(WREN, line -> true, found -> found.size() == 2);
        assertEquals(List.of(WREN + "|4", WREN + "|3"), read);
    }

    /** Lines and characters of two bytes across the blocks' borders come out whole, at each place a border can fall. */
    @Test
    void linesAcrossTheBordersOfBlocksAreWhole() throws IOException {
        for (int shift = 0; shift < 4; shift++) {
            String wide = "\u00e9".repeat(DiaryReader.BLOCK / 2 - 5);
            String shifted = "a".repeat(shift);
            day("2027-01-01", WREN + "|first", WREN + "|" + wide, WREN + "|" + shifted + wide, WREN + "|last" + shifted);
            assertEquals(List.of("last" + shifted, shifted + wide, wide, "first"), newest(10), "shift " + shift);
        }
    }

    @Test
    void aLineCutOffAndOneTooLongArePassedOver() throws IOException {
        Files.writeString(folder.resolve("2027-01-01.jsonl"), WREN + "|1\n" + WREN + "|"
                + "x".repeat(DiaryReader.LONGEST_LINE) + "\n" + WREN + "|2\n" + WREN + " cut o", StandardCharsets.UTF_8);
        assertEquals(List.of("2", "1"), newest(10));
    }

    @Test
    void theFirstDayIsThatOfTheOldestFileThatNamesThem() throws IOException {
        day("2026-12-20", "other|1");
        day("2026-12-21", "other|1", WREN + "|1");
        day("2027-01-01", WREN + "|2");
        DiaryReader inTheFolder = new DiaryReader(folder, DiaryReaderTest::parse);
        assertEquals(Optional.of(LocalDate.of(2026, 12, 21)), inTheFolder.firstDay(WREN));
        assertEquals(Optional.empty(), inTheFolder.firstDay("nobody"));
    }

    /** Seen by what is put in an older file afterwards, which the log itself never does: it is not read again. */
    @Test
    void theFirstDayIsLookedUpOnceAndNothingOlderIsReadAgain() throws IOException {
        day("2026-12-20", "other|1");
        day("2026-12-21", WREN + "|1");
        DiaryReader reader = new DiaryReader(folder, DiaryReaderTest::parse);
        assertEquals(1, reader.newest(WREN, line -> true, found -> found.size() == 10).size());
        day("2026-12-20", WREN + "|0");
        assertEquals(1, reader.newest(WREN, line -> true, found -> found.size() == 10).size());
        assertEquals(Optional.of(LocalDate.of(2026, 12, 21)), reader.firstDay(WREN));
    }

    @Test
    void thatNothingNamesThemIsNotRemembered() throws IOException {
        DiaryReader reader = new DiaryReader(folder, DiaryReaderTest::parse);
        assertEquals(List.of(), reader.newest(WREN, line -> true, found -> found.size() == 10));
        day("2027-01-01", WREN + "|1");
        assertEquals(1, reader.newest(WREN, line -> true, found -> found.size() == 10).size());
    }

    @Test
    void withNoFolderYetThereIsNothing() throws IOException {
        DiaryReader reader = new DiaryReader(folder.resolve("none"), DiaryReaderTest::parse);
        assertEquals(List.of(), reader.newest(WREN, line -> true, found -> found.size() == 10));
        assertEquals(Optional.empty(), reader.firstDay(WREN));
    }

    /** Only files of the log's own form: a person may keep a copy beside them. */
    @Test
    void aFileOfAnotherNameIsNotRead() throws IOException {
        Files.writeString(folder.resolve("2027-01-01 copy.jsonl"), WREN + "|1\n", StandardCharsets.UTF_8);
        assertEquals(List.of(), newest(10));
    }
}
